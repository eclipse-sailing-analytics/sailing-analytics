package com.sap.sailing.domain.leaderboard.impl;

import java.util.Arrays;
import java.util.Optional;

import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.common.ScoringSchemeType;
import com.sap.sailing.domain.leaderboard.Leaderboard;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingPolicy;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingPolicyContext;
import com.sap.sailing.domain.tracking.WindLegTypeAndLegBearingAndORCPerformanceCurveCache;
import com.sap.sse.common.TimePoint;
import com.sap.sse.common.Util.Pair;

/**
 * Eliminates the A8.1 comparison (sort scores by better/worst and compare one by one) and hence
 * defaults to A8.2 (last race, second-to-last race, etc.).
 * 
 * @author Axel Uhl (d043530)
 *
 */
public class LowPointA82Only extends LowPoint {
    private static final long serialVersionUID = 4715596377202890920L;
    private static final Optional<LeaderboardRankingPolicy> RANKING_POLICY = Optional.of(new LeaderboardRankingPolicy(Arrays.asList(
            DefaultLeaderboardRankingRules.AUTHORITATIVE_FLEETS,
            DefaultLeaderboardRankingRules.LATEST_MEDAL_STAGE,
            DefaultLeaderboardRankingRules.PROVISIONAL_FLEETS,
            DefaultLeaderboardRankingRules.PARTICIPATION,
            DefaultLeaderboardRankingRules.TOTAL_POINTS,
            DefaultLeaderboardRankingRules.MEDAL_POINTS,
            DefaultLeaderboardRankingRules.LAST_RACE,
            DefaultLeaderboardRankingRules.STABLE_DISPLAY_ORDER)));

    @Override
    public int compareByBetterScore(final Competitor o1, final Iterable<Pair<RaceColumn, Double>> o1Scores, final Competitor o2,
            final Iterable<Pair<RaceColumn, Double>> o2Scores, final Iterable<RaceColumn> raceColumnsToConsider, final boolean nullScoresAreBetter,
            final TimePoint timePoint, final Leaderboard leaderboard,
            final Map<Competitor, Set<RaceColumn>> discardedRaceColumnsPerCompetitor,
            final BiFunction<Competitor, RaceColumn, Double> totalPointsSupplier, final WindLegTypeAndLegBearingAndORCPerformanceCurveCache cache) {
        return 0;
    }
    
    @Override
    public ScoringSchemeType getType() {
        return ScoringSchemeType.LOW_POINT_A82_ONLY;
    }

    /**
     * Supplies this preset's complete ordinary sequence, in exactly this order:
     * <ol>
     * <li>{@link DefaultLeaderboardRankingRules#AUTHORITATIVE_FLEETS}</li>
     * <li>{@link DefaultLeaderboardRankingRules#LATEST_MEDAL_STAGE}</li>
     * <li>{@link DefaultLeaderboardRankingRules#PROVISIONAL_FLEETS}</li>
     * <li>{@link DefaultLeaderboardRankingRules#PARTICIPATION}</li>
     * <li>{@link DefaultLeaderboardRankingRules#TOTAL_POINTS}</li>
     * <li>{@link DefaultLeaderboardRankingRules#MEDAL_POINTS}</li>
     * <li>{@link DefaultLeaderboardRankingRules#LAST_RACE}</li>
     * <li>{@link DefaultLeaderboardRankingRules#STABLE_DISPLAY_ORDER}</li>
     * </ol>
     * Both Medal and overall best-score comparisons (Racing Rules of Sailing A8.1) are omitted.
     * The last-race comparison still uses the overall total-points scope; this is not a Medal-only
     * last-race policy.
     * <p>
     * Only an exact {@link LowPointA82Only} instance opts in here. An unreviewed subclass retains legacy
     * callbacks, even if it inherits this preset's name; it may explicitly override this method to
     * provide its own composition. The shared policy contains stateless reusable rule instances.
     */
    @Override
    public Optional<LeaderboardRankingPolicy> getLeaderboardRankingPolicy(final LeaderboardRankingPolicyContext context) {
        return getClass() == LowPointA82Only.class ? RANKING_POLICY : Optional.empty();
    }
}
