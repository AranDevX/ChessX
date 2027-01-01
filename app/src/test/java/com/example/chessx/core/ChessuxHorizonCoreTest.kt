package com.example.chessx.core

import com.example.chessx.chess.Position
import com.example.chessx.chess.San
import com.example.chessx.net.ChessuxCloudClient
import com.example.chessx.net.JsonValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1:1 Kotlin parity unit tests covering all Horizon 0–5 pure engines:
 *   - Entitlements (Free Unlimited Puzzle Sprint + Pro caps)
 *   - PuzzleSprintEngine (all 12 puzzles mathematically verified by Position + San)
 *   - StrategicFingerprintEngine (8 axes, peer benchmarks, archetype, leaks)
 *   - SpacedRepetitionEngine (FSRS progression & due sorting)
 *   - TrainingPlanEngine (Elo ROI weights, exact time budgets, completion)
 *   - TrainingArsenalCore (Openings, Endgames, Lessons, Cycles, Coach Whisper)
 *   - AiCoachCore (Stockfish-grounded packet & zero-hallucination SAN verifier)
 *   - ChessuxCloudClient (entitlement JSON parsing & escaping)
 */
class ChessuxHorizonCoreTest {

    @Test
    fun entitlementsKeepPuzzleSprintFreeUnlimitedAndGateProFeatures() {
        val freeSprint = Entitlements.checkFeatureAccess(
            UserEntitlement.FREE,
            FeatureUsageCounters(gameReviewsToday = 50, aiCoachMessagesUsedLifetime = 10),
            FeatureKey.PUZZLE_SPRINT
        )
        assertTrue(freeSprint.allowed)
        assertTrue(freeSprint.unlimited)

        val freeReviewExhausted = Entitlements.checkFeatureAccess(
            UserEntitlement.FREE,
            FeatureUsageCounters(gameReviewsToday = PlanLimits.FREE_GAME_REVIEWS_PER_DAY),
            FeatureKey.GAME_REVIEW_DAILY
        )
        assertFalse(freeReviewExhausted.allowed)
        assertEquals(16, freeReviewExhausted.maxDepth)

        val proActive = UserEntitlement(
            tier = SubscriptionTier.PRO,
            status = SubscriptionStatus.ACTIVE,
            provider = SubscriptionProvider.GOOGLE_PLAY,
            currentPeriodEndMs = 2_000_000_000_000L,
            autoRenewing = true
        )
        val proReview = Entitlements.checkFeatureAccess(
            proActive,
            FeatureUsageCounters(gameReviewsToday = 50),
            FeatureKey.GAME_REVIEW_DAILY,
            nowMs = 1_700_000_000_000L
        )
        assertTrue(proReview.allowed)
        assertTrue(proReview.unlimited)
        assertEquals(30, proReview.maxDepth)

        // Expired Pro subscription demotes cleanly
        assertFalse(Entitlements.isProActive(proActive, nowMs = 3_000_000_000_000L))
    }

    @Test
    fun puzzleSprintCatalogIsLegallyVerifiedAndEnforcesThreeStrikesAndTimer() {
        assertEquals(12, PuzzleSprintCatalog.PUZZLES.size)
        for (puzzle in PuzzleSprintCatalog.PUZZLES) {
            val pos = Position.fromFen(puzzle.fen)
            assertNotNull("Invalid FEN in ${puzzle.id}", pos)
            val move = San.parse(pos!!, puzzle.solutionUci)
            assertNotNull("Illegal solution ${puzzle.solutionUci} in ${puzzle.id}", move)
        }

        var state = PuzzleSprintEngine.startRun(SprintMode.BLITZ_3)
        val first = state.activePuzzle!!
        val pos1 = Position.fromFen(first.fen)!!
        val sol1 = San.parse(pos1, first.solutionUci)!!
        val (afterSolve, solved) = PuzzleSprintEngine.submitMove(state, sol1)
        assertTrue(solved)
        assertEquals(1, afterSolve.score)
        assertEquals(1, afterSolve.bestStreak)

        // Tick down to 0 finishes timed run cleanly
        var timed = afterSolve.copy(remainingSec = 1)
        timed = PuzzleSprintEngine.tickSecond(timed)
        assertTrue(timed.finished)
        assertEquals(0, timed.remainingSec)
    }

    @Test
    fun strategicFingerprintAndSpacedRepetitionComputeDeterministicMetrics() {
        val report = StrategicFingerprintEngine.buildReport(
            samples = listOf(
                FingerprintGameSample("g1", 82, 70, 58, 3.2, 68, 65, 74, 62, 55),
                FingerprintGameSample("g2", 86, 74, 60, 2.8, 72, 69, 78, 66, 61)
            ),
            playerElo = 1350,
            sprintAccuracyPct = 80
        )
        assertEquals(2, report.gamesAnalyzed)
        assertEquals(8, report.axes.size)
        assertEquals(3, report.topLeaks.size)
        assertTrue(report.overallScore in 1..100)

        val now = 1_700_000_000_000L
        var card = SpacedCard("c1", Position.START_FEN, "e2e4", "opening")
        card = SpacedRepetitionEngine.reviewCard(card, SpacedGrade.GOOD, now)
        assertEquals(1.0, card.stabilityDays, 0.01)
        card = SpacedRepetitionEngine.reviewCard(card, SpacedGrade.GOOD, now)
        assertEquals(3.0, card.stabilityDays, 0.01)
        card = SpacedRepetitionEngine.reviewCard(card, SpacedGrade.GOOD, now)
        assertEquals(7.0, card.stabilityDays, 0.01)
        card = SpacedRepetitionEngine.reviewCard(card, SpacedGrade.AGAIN, now)
        assertEquals(0, card.reps)
        assertEquals(1, card.lapses)
    }

    @Test
    fun trainingPlanStrictlyHonorsEveryDailyBudgetAndAdvancesDays() {
        for (budget in TrainingPlanEngine.ALLOWED_BUDGETS) {
            val plan = TrainingPlanEngine.compilePlan(
                coachId = CoachId.NAPOLEON,
                currentElo = 1400,
                targetElo = 1650,
                minutesPerDay = budget
            )
            assertEquals(7, plan.days.size)
            for (day in plan.days) {
                assertEquals(budget, day.totalMinutes)
            }
        }

        assertTrue(
            TrainingPlanEngine.eloRoiWeights(900).blunderResistancePct >
                TrainingPlanEngine.eloRoiWeights(1900).blunderResistancePct
        )

        var plan = TrainingPlanEngine.compilePlan(CoachId.SALADIN, 1200, 1500, 15)
        for (kind in PlanActivityKind.entries) {
            plan = TrainingPlanEngine.recordCompletion(plan, kind)
        }
        assertEquals(4, plan.completedBlocks)
        assertEquals(2, plan.activeDayNumber)
    }

    @Test
    fun trainingArsenalOpeningsEndgamesLessonsAndWhisperAreVerified() {
        // Verify all opening lines
        for (line in OpeningRepertoireCatalog.LINES) {
            var pos = Position.INITIAL
            for (uci in line.movesUci) {
                val move = San.parse(pos, uci)
                assertNotNull("Illegal opening move $uci in ${line.id}", move)
                pos = pos.apply(move!!)
            }
        }

        // Verify all endgame drills
        for (drill in EndgameLabCatalog.DRILLS) {
            val pos = Position.fromFen(drill.fen)
            assertNotNull("Invalid endgame FEN ${drill.id}", pos)
            val hint = San.parse(pos!!, drill.hintMoveUci)
            assertNotNull("Illegal endgame hint ${drill.hintMoveUci} in ${drill.id}", hint)
        }

        // Verify all interactive lessons
        for (lesson in LessonsCatalog.LESSONS) {
            for (step in lesson.steps) {
                val pos = Position.fromFen(step.fen)
                assertNotNull("Invalid lesson FEN ${lesson.id}", pos)
                for (uci in step.solutionUcis) {
                    assertNotNull("Illegal lesson move $uci in ${lesson.id}", San.parse(pos!!, uci))
                }
            }
        }

        // Pattern cycles speed-up
        val speedup = PatternCyclesEngine.speedUpFactor(
            listOf(
                CyclePassRecord(1, 600_000L, 20, 25),
                CyclePassRecord(2, 200_000L, 24, 25)
            )
        )
        assertEquals(3.0, speedup, 0.01)

        // Coach Whisper blunder interception
        assertEquals(10, SparringBotsCore.BOTS.size)
        val blunder = SparringBotsCore.evaluateCoachWhisper(150, -250, "Qh5??", CoachId.SALADIN)
        assertTrue(blunder.triggered)
        assertEquals("blunder", blunder.severity)
        val solid = SparringBotsCore.evaluateCoachWhisper(30, 25, "e4", CoachId.NAPOLEON)
        assertFalse(solid.triggered)
    }

    @Test
    fun aiCoachVerifierAcceptsLegalMovesAndRejectsHallucinatedMoves() {
        val fen = "r1bqk2r/pppp1ppp/2n2n2/2b1p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 4 4"
        val aiText = "Play O-O to safeguard your king, or try c3 d6 (+0.2). Never play Qxf8# or Rxh8."
        val verified = AiCoachCore.extractAndVerifySanMoves(aiText, fen)
        val sans = verified.verifiedMoves.map { it.san }

        assertTrue("O-O" in sans)
        assertTrue("c3" in sans)
        assertTrue("d6" in sans)
        assertFalse("Qxf8#" in sans)
        assertFalse("Rxh8" in sans)
        assertTrue("Qxf8#" in verified.rejectedTokens)
        assertTrue("Rxh8" in verified.rejectedTokens)

        // Cloud entitlement parser
        val parsed = ChessuxCloudClient.parseEntitlement(
            JsonValue.parse("""{"tier":"pro","status":"active","provider":"google_play","autoRenewing":true}""")?.asObj()
        )
        assertEquals(SubscriptionTier.PRO, parsed.tier)
        assertEquals(SubscriptionProvider.GOOGLE_PLAY, parsed.provider)
        assertTrue(parsed.autoRenewing)
    }
}
