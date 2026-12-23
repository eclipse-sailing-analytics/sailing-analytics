package com.sap.sailing.domain.leaderboard.impl;

import java.util.Map;
import java.util.Optional;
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
 * Turns off the A8.1 comparison for opening series tie-breaking, thus defaulting to A8.2 (last race,
 * then second-to-last, etc.).
 * 
 * @author Axel Uhl (d043530)
 *
 */
public class LowPointFirstToWinThreeRacesA82Only extends LowPointFirstToWinThreeRaces {
    private static final long serialVersionUID = 8820858236331467431L;

    /** Explicit opt-in retains the overridden Opening tie policy in every dependent Opening calculation. */
    @Override
    public Optional<LeaderboardRankingPolicy> getLeaderboardRankingPolicy(final LeaderboardRankingPolicyContext context) {
        return getClass() == LowPointFirstToWinThreeRacesA82Only.class ? createWinBasedLeaderboardRankingPolicy(context) : Optional.empty();
    }

    @Override
    protected int compareByA81TieBreak(final Competitor o1, final Iterable<Pair<RaceColumn, Double>> o1Scores, final Competitor o2,
            final Iterable<Pair<RaceColumn, Double>> o2Scores, final Iterable<RaceColumn> raceColumnsToConsider, final boolean nullScoresAreBetter,
            final TimePoint timePoint, final Leaderboard leaderboard,
            final Map<Competitor, Set<RaceColumn>> discardedRaceColumnsPerCompetitor,
            final BiFunction<Competitor, RaceColumn, Double> totalPointsSupplier, final WindLegTypeAndLegBearingAndORCPerformanceCurveCache cache) {
        return 0;
    }

    @Override
    public ScoringSchemeType getType() {
        return ScoringSchemeType.LOW_POINT_FIRST_TO_WIN_THREE_RACES_A82_ONLY;
    }
}
