package com.sap.sailing.domain.leaderboard.impl;

import java.util.Comparator;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Supplier;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.leaderboard.Leaderboard;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingRule;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingPolicy;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingPolicyContext;
import com.sap.sailing.domain.leaderboard.ScoringScheme;
import com.sap.sailing.domain.tracking.WindLegTypeAndLegBearingAndORCPerformanceCurveCache;
import com.sap.sse.common.TimePoint;

/**
 * Internal calculation behind {@link LeaderboardTotalRankComparator}: prepares the scoring inputs for one
 * comparator and decides the order of two competitors in a leaderboard. A negative comparison result places
 * the first competitor ahead of the second. This is a pairwise ordering operation, not a calculation of a
 * competitor's numeric rank or an assignment of points to race results.
 * <p>
 * The public comparator delegates through this boundary so that its constructors and protected extension
 * surface can remain compatible while ranking policies are migrated independently of their callers.
 * {@link #create} selects the implementation once for each comparator:
 * <ul>
 * <li>{@link ComposedLeaderboardTotalRankCalculation} executes an ordered sequence of
 * {@link LeaderboardRankingRule ranking rules} supplied by
 * {@link ScoringScheme#getLeaderboardRankingPolicy(LeaderboardRankingPolicyContext)}. Rules can be standard implementations
 * or implementations from an independent bundle; the factory has no scheme-class catalogue.</li>
 * <li>{@link LegacyLeaderboardTotalRankCalculation} preserves the historical {@link ScoringScheme} callback
 * sequence when the scheme supplies no composed policy. The ordinary {@link LowPoint} and
 * {@link LowPointA82Only} providers explicitly opt in only their exact concrete classes, preserving
 * subclass callbacks until a subclass supplies its own policy.</li>
 * </ul>
 * Both paths use {@link AbstractLeaderboardTotalRankCalculation} to prepare total points, net points and
 * the leaderboard's discard decisions eagerly. These caches belong to one comparator, its time point and
 * its selected race columns; construct a new comparator when those inputs need to be refreshed. Preparation
 * is shared, but policy decisions are separate: each comparison builds {@link LeaderboardRankComparisonImpl pair-specific
 * evidence}, including fleet precedence and score resets, for the selected implementation to consume.
 * Opening Series ranks remain lazy and are cached only if a scheme requests them, for example to determine
 * promotion to a later Medal stage.
 * <p>
 * This boundary selects ranking behavior; it does not replace the authoritative configuration on the
 * leaderboard, its regatta, series or race columns. Point assignment, corrections, penalties, factors,
 * score validity and discard rules retain their existing providers. Nor is a calculation an immutable
 * snapshot of the whole domain: comparison still consults the model for information such as carried points
 * and score validity. Keeping these responsibilities distinct allows ranking rules to be composed without
 * silently changing the scoring inputs or bypassing specialized scheme callbacks.
 */
interface LeaderboardTotalRankCalculation extends Comparator<Competitor> {
    /**
     * Selects and prepares the calculation owned by a new {@link LeaderboardTotalRankComparator}. Both
     * implementations use the supplied total-points function, derive net points through the leaderboard,
     * and obtain discards from its configured rule. Restricting the selected columns also restricts the
     * races considered for discards: for example, a four-race prefix cannot activate a discard requiring
     * five completed races merely because later columns exist in the leaderboard.
     * <p>
     * The captured {@code leaderboard} and {@code leaderboardAccessor} have intentionally different roles.
     * Eager preparation and any later Opening Series calculation use the captured object. Comparison-time
     * access uses the supplier, preserving dispatch to {@link LeaderboardTotalRankComparator#getLeaderboard()}
     * overrides. The supplier must not be invoked during construction, when a comparator subclass may not
     * yet have initialized the state used by its override.
     *
     * @param leaderboard
     *            captured leaderboard providing competitors and authoritative score/discard preparation
     * @param leaderboardAccessor
     *            virtual leaderboard access for comparisons; retained without being invoked here
     * @param timePoint
     *            scoring time used in preparation and subsequent comparison callbacks
     * @param scoringScheme
     *            scheme whose policy provider selects the ranking path and whose callbacks adapt scoring behavior;
     *            does not replace the leaderboard's own scheme where its existing preparation requires it
     * @param nullScoresAreBetter
     *            missing-score ordering passed to the scheme's score comparisons
     * @param raceColumnsToConsider
     *            repeatably iterable columns in leaderboard order; defines the score and discard scope
     * @param totalPointsSupplier
     *            source of total points per competitor and column, optionally backed by a caller's existing cache
     * @param cache
     *            caller-provided tracking calculation cache passed through to scoring and ranking callbacks
     * @return a new calculation with eagerly prepared scores and discard decisions, ready for repeated pair comparisons
     */
    static LeaderboardTotalRankCalculation create(final Leaderboard leaderboard,
            final Supplier<Leaderboard> leaderboardAccessor, final TimePoint timePoint, final ScoringScheme scoringScheme,
            final boolean nullScoresAreBetter, final Iterable<RaceColumn> raceColumnsToConsider,
            final BiFunction<Competitor, RaceColumn, Double> totalPointsSupplier,
            final WindLegTypeAndLegBearingAndORCPerformanceCurveCache cache) {
        final LeaderboardTotalRankCalculation result;
        final LeaderboardRankingPolicyContext policyContext = new LeaderboardRankingPolicyContext(leaderboard, raceColumnsToConsider,
                timePoint, nullScoresAreBetter);
        final Optional<LeaderboardRankingPolicy> policy = Objects.requireNonNull(scoringScheme.getLeaderboardRankingPolicy(policyContext),
                "ScoringScheme.getLeaderboardRankingPolicy must return a non-null Optional");
        if (policy.isPresent()) {
            result = new ComposedLeaderboardTotalRankCalculation(leaderboard, leaderboardAccessor, timePoint, scoringScheme,
                    nullScoresAreBetter, raceColumnsToConsider, totalPointsSupplier, cache, policy.get(), policyContext);
        } else {
            result = new LegacyLeaderboardTotalRankCalculation(leaderboard, leaderboardAccessor, timePoint, scoringScheme,
                    nullScoresAreBetter, raceColumnsToConsider, totalPointsSupplier, cache);
        }
        return result;
    }
}
