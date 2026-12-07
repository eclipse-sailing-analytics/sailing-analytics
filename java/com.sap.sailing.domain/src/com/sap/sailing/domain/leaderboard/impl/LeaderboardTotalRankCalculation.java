package com.sap.sailing.domain.leaderboard.impl;

import java.util.Comparator;
import java.util.function.BiFunction;
import java.util.function.Supplier;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.leaderboard.Leaderboard;
import com.sap.sailing.domain.leaderboard.ScoringScheme;
import com.sap.sailing.domain.tracking.WindLegTypeAndLegBearingAndORCPerformanceCurveCache;
import com.sap.sse.common.TimePoint;

/** Internal selection boundary shared by all total-rank comparator construction paths. */
interface LeaderboardTotalRankCalculation extends Comparator<Competitor> {
    /**
     * Creates calculation-local caches eagerly; the virtual leaderboard accessor is used only when comparing.
     * Scheme callbacks, supplied points and authoritative leaderboard settings retain their existing roles.
     */
    static LeaderboardTotalRankCalculation create(final Leaderboard leaderboard,
            final Supplier<Leaderboard> leaderboardAccessor, final TimePoint timePoint, final ScoringScheme scoringScheme,
            final boolean nullScoresAreBetter, final Iterable<RaceColumn> raceColumnsToConsider,
            final BiFunction<Competitor, RaceColumn, Double> totalPointsSupplier,
            final WindLegTypeAndLegBearingAndORCPerformanceCurveCache cache) {
        final LeaderboardTotalRankCalculation result;
        // Concrete-class opt-in protects specialized or externally supplied LowPoint overrides.
        if (scoringScheme.getClass() == LowPoint.class || scoringScheme.getClass() == LowPointA82Only.class) {
            result = new ComposedLeaderboardTotalRankCalculation(leaderboard, leaderboardAccessor, timePoint, scoringScheme,
                    nullScoresAreBetter, raceColumnsToConsider, totalPointsSupplier, cache,
                    scoringScheme.getClass() == LowPoint.class ? ComposedLeaderboardTotalRankCalculation.RankingPolicy.LOW_POINT
                            : ComposedLeaderboardTotalRankCalculation.RankingPolicy.A82_ONLY);
        } else {
            result = new LegacyLeaderboardTotalRankCalculation(leaderboard, leaderboardAccessor, timePoint, scoringScheme,
                    nullScoresAreBetter, raceColumnsToConsider, totalPointsSupplier, cache);
        }
        return result;
    }
}
