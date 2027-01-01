package com.example.chessx.core

/**
 * 1:1 Kotlin parity port of `web/src/core/entitlements.ts` and `web/src/core/billingPlan.ts`.
 *
 * Pure JVM Kotlin (zero Android imports) so all entitlement, quota, and pricing rules
 * stay identical between Android (`BillingClient` v7+) and `https://chessux.com`.
 *
 * Core product invariant:
 *   [FeatureKey.PUZZLE_SPRINT] (3-Min Blitz, 5-Min Classic, Survival) is ALWAYS
 *   unlimited and free for every player.
 */
enum class SubscriptionTier { FREE, PRO }

enum class SubscriptionProvider { NONE, GOOGLE_PLAY, STRIPE, PADDLE, DEV_PREVIEW }

enum class SubscriptionStatus { NONE, ACTIVE, TRIALING, PAST_DUE, CANCELED }

enum class FeatureKey {
    PUZZLE_SPRINT,
    GAME_REVIEW_DAILY,
    GAME_REVIEW_MAX_DEPTH,
    SCREENSHOT_SCAN_DAILY,
    PUZZLE_CLIMB_DAILY,
    PRINCIPLES_BATCH_10_100,
    STRATEGIC_FINGERPRINT_FULL,
    ADAPTIVE_TRAINING_PLAN,
    PATTERN_CYCLES,
    OPENING_REPERTOIRE,
    ENDGAME_CONVERSION_LAB,
    INTERACTIVE_LESSONS,
    COMMANDER_BOTS,
    AI_SUPER_COACH
}

data class UserEntitlement(
    val tier: SubscriptionTier = SubscriptionTier.FREE,
    val status: SubscriptionStatus = SubscriptionStatus.NONE,
    val provider: SubscriptionProvider = SubscriptionProvider.NONE,
    val currentPeriodEndMs: Long? = null,
    val autoRenewing: Boolean = false
) {
    companion object {
        val FREE = UserEntitlement()
    }
}

data class FeatureUsageCounters(
    val gameReviewsToday: Int = 0,
    val screenshotScansToday: Int = 0,
    val puzzleClimbsToday: Int = 0,
    val patternCycleSetsCreated: Int = 0,
    val openingLinesCreated: Int = 0,
    val aiCoachMessagesUsedLifetime: Int = 0,
    val aiCoachMessagesUsedThisMonth: Int = 0
)

data class FeatureAccessDecision(
    val feature: FeatureKey,
    val allowed: Boolean,
    val unlimited: Boolean,
    val remaining: Int? = null,
    val limit: Int? = null,
    val maxDepth: Int? = null,
    val upgradeReason: String? = null
)

data class PlanComparisonRow(
    val feature: String,
    val freeValue: String,
    val proValue: String,
    val highlight: Boolean = false
)

object PlanLimits {
    const val FREE_GAME_REVIEWS_PER_DAY = 5
    const val FREE_GAME_REVIEW_MAX_DEPTH = 16
    const val FREE_SCREENSHOT_SCANS_PER_DAY = 3
    const val FREE_PUZZLE_CLIMBS_PER_DAY = 15
    const val FREE_PATTERN_CYCLE_SETS = 1
    const val FREE_OPENING_LINES = 1
    const val FREE_AI_COACH_TRIAL_LIFETIME = 3

    const val PRO_GAME_REVIEW_MAX_DEPTH = 30
    const val PRO_AI_COACH_MONTHLY_MESSAGES = 250
}

object ProPricingMeta {
    const val MONTHLY_PRODUCT_ID = "chessux_pro_monthly"
    const val YEARLY_PRODUCT_ID = "chessux_pro_yearly"
    const val MONTHLY_DISPLAY_USD = "$4.99/mo"
    const val YEARLY_DISPLAY_USD = "$34.99/yr"
    const val YEARLY_MONTHLY_EQUIV_USD = "~$2.92/mo"
    const val YEARLY_SAVINGS_PCT = 42

    val COMPARISON_ROWS: List<PlanComparisonRow> = listOf(
        PlanComparisonRow(
            "Puzzle Sprint (3-Min, 5-Min & Survival)",
            "Unlimited Free",
            "Unlimited Free",
            highlight = true
        ),
        PlanComparisonRow("Stockfish 19 Game Review", "5/day · Depth 16", "Unlimited · Depth 20–30"),
        PlanComparisonRow("Screenshot-to-FEN Scanner", "3/day", "Unlimited"),
        PlanComparisonRow("8-Axis Strategic Fingerprint", "1-game Preview", "Full Dossier + Deltas"),
        PlanComparisonRow("Adaptive Training Plan + FSRS", "Day 1 Preview", "Full 4-Week Plan"),
        PlanComparisonRow("Pattern Cycles & Openings", "Starter Sets", "All 12 Repertoires + Unlimited"),
        PlanComparisonRow("Endgame Lab & Concept Lessons", "Starters", "24 Endgames + 20 Lessons"),
        PlanComparisonRow("Commander Bots & Coach Whisper", "700 & 1000 Elo", "All 10 Bots + Whisper"),
        PlanComparisonRow("Grand Strategist AI Coach", "3 Trial Sessions", "250 Grounded / mo")
    )
}

object Entitlements {

    fun isProActive(
        entitlement: UserEntitlement,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (entitlement.tier != SubscriptionTier.PRO) return false
        if (entitlement.status != SubscriptionStatus.ACTIVE &&
            entitlement.status != SubscriptionStatus.TRIALING
        ) {
            return false
        }
        val endMs = entitlement.currentPeriodEndMs ?: return true
        return endMs > nowMs
    }

    fun checkFeatureAccess(
        entitlement: UserEntitlement,
        usage: FeatureUsageCounters,
        feature: FeatureKey,
        nowMs: Long = System.currentTimeMillis()
    ): FeatureAccessDecision {
        val pro = isProActive(entitlement, nowMs)
        return when (feature) {
            FeatureKey.PUZZLE_SPRINT -> FeatureAccessDecision(
                feature = feature,
                allowed = true,
                unlimited = true
            )

            FeatureKey.GAME_REVIEW_DAILY -> if (pro) {
                FeatureAccessDecision(
                    feature = feature,
                    allowed = true,
                    unlimited = true,
                    maxDepth = PlanLimits.PRO_GAME_REVIEW_MAX_DEPTH
                )
            } else {
                val limit = PlanLimits.FREE_GAME_REVIEWS_PER_DAY
                val remaining = (limit - usage.gameReviewsToday).coerceAtLeast(0)
                FeatureAccessDecision(
                    feature = feature,
                    allowed = remaining > 0,
                    unlimited = false,
                    remaining = remaining,
                    limit = limit,
                    maxDepth = PlanLimits.FREE_GAME_REVIEW_MAX_DEPTH,
                    upgradeReason = if (remaining > 0) null else
                        "Daily free Game Review limit reached. Upgrade to Chessux Pro for unlimited Depth-30 reviews."
                )
            }

            FeatureKey.GAME_REVIEW_MAX_DEPTH -> FeatureAccessDecision(
                feature = feature,
                allowed = true,
                unlimited = pro,
                maxDepth = if (pro) PlanLimits.PRO_GAME_REVIEW_MAX_DEPTH else PlanLimits.FREE_GAME_REVIEW_MAX_DEPTH,
                upgradeReason = if (pro) null else "Unlock Stockfish Depth 20–30 with Chessux Pro."
            )

            FeatureKey.SCREENSHOT_SCAN_DAILY -> quotaGate(
                feature,
                pro,
                usage.screenshotScansToday,
                PlanLimits.FREE_SCREENSHOT_SCANS_PER_DAY,
                "Daily free scan limit reached. Upgrade to Chessux Pro for unlimited scans."
            )

            FeatureKey.PUZZLE_CLIMB_DAILY -> quotaGate(
                feature,
                pro,
                usage.puzzleClimbsToday,
                PlanLimits.FREE_PUZZLE_CLIMBS_PER_DAY,
                "Daily free Puzzle Climb limit reached — play unlimited Puzzle Sprint free or upgrade to Pro."
            )

            FeatureKey.PATTERN_CYCLES -> quotaGate(
                feature,
                pro,
                usage.patternCycleSetsCreated,
                PlanLimits.FREE_PATTERN_CYCLE_SETS,
                "Free tier includes 1 Pattern Cycle set. Upgrade to Pro for unlimited sets."
            )

            FeatureKey.OPENING_REPERTOIRE -> quotaGate(
                feature,
                pro,
                usage.openingLinesCreated,
                PlanLimits.FREE_OPENING_LINES,
                "Free tier includes 1 starter opening repertoire. Upgrade to Pro for all 12."
            )

            FeatureKey.AI_SUPER_COACH -> if (pro) {
                val limit = PlanLimits.PRO_AI_COACH_MONTHLY_MESSAGES
                val remaining = (limit - usage.aiCoachMessagesUsedThisMonth).coerceAtLeast(0)
                FeatureAccessDecision(
                    feature = feature,
                    allowed = remaining > 0,
                    unlimited = false,
                    remaining = remaining,
                    limit = limit,
                    upgradeReason = if (remaining > 0) null else
                        "Monthly Pro AI Super Coach allowance reached until next billing cycle."
                )
            } else {
                val limit = PlanLimits.FREE_AI_COACH_TRIAL_LIFETIME
                val remaining = (limit - usage.aiCoachMessagesUsedLifetime).coerceAtLeast(0)
                FeatureAccessDecision(
                    feature = feature,
                    allowed = remaining > 0,
                    unlimited = false,
                    remaining = remaining,
                    limit = limit,
                    upgradeReason = if (remaining > 0) null else
                        "Your 3 free AI Super Coach trial sessions are complete. Upgrade to Chessux Pro."
                )
            }

            FeatureKey.PRINCIPLES_BATCH_10_100,
            FeatureKey.STRATEGIC_FINGERPRINT_FULL,
            FeatureKey.ADAPTIVE_TRAINING_PLAN,
            FeatureKey.ENDGAME_CONVERSION_LAB,
            FeatureKey.INTERACTIVE_LESSONS,
            FeatureKey.COMMANDER_BOTS -> FeatureAccessDecision(
                feature = feature,
                allowed = pro,
                unlimited = pro,
                upgradeReason = if (pro) null else "Included in Chessux Pro (via Google Play)."
            )
        }
    }

    private fun quotaGate(
        feature: FeatureKey,
        pro: Boolean,
        used: Int,
        freeLimit: Int,
        reason: String
    ): FeatureAccessDecision {
        if (pro) {
            return FeatureAccessDecision(feature = feature, allowed = true, unlimited = true)
        }
        val remaining = (freeLimit - used).coerceAtLeast(0)
        return FeatureAccessDecision(
            feature = feature,
            allowed = remaining > 0,
            unlimited = false,
            remaining = remaining,
            limit = freeLimit,
            upgradeReason = if (remaining > 0) null else reason
        )
    }
}
