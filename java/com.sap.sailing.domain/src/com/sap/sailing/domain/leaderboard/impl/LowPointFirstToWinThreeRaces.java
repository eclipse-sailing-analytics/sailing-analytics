package com.sap.sailing.domain.leaderboard.impl;

import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.leaderboard.Leaderboard;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingPolicy;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingPolicyContext;
import com.sap.sailing.domain.tracking.WindLegTypeAndLegBearingAndORCPerformanceCurveCache;
import com.sap.sse.common.TimePoint;

/**
 * Concrete historical first-to-three-wins preset. The sporting rules and retained callbacks are
 * documented in {@link AbstractLowPointFirstToWinThreeRaces}; this class selects its heat-based
 * ranking policy and bulk win/display preparation. Subclasses inherit those choices normally.
 * Formats requiring different callbacks without these policies should extend the abstract base.
 */
public class LowPointFirstToWinThreeRaces extends AbstractLowPointFirstToWinThreeRaces {
    private static final long serialVersionUID = 7072175334160798617L;

    @Override
    public Optional<LeaderboardRankingPolicy> getLeaderboardRankingPolicy(final LeaderboardRankingPolicyContext context) {
        return createWinBasedLeaderboardRankingPolicy(context);
    }

    @Override
    public Optional<Map<Competitor, Integer>> prepareWinCounts(final Leaderboard leaderboard,
            final RaceColumn column, final TimePoint timePoint, final Function<Competitor, Double> points,
            final WindLegTypeAndLegBearingAndORCPerformanceCurveCache cache) {
        return Optional.of(prepareMedalWinCounts(leaderboard, column, timePoint, points, cache));
    }

    @Override
    public Optional<Function<Competitor, Double>> prepareNetPoints(final AbstractSimpleLeaderboardImpl leaderboard,
            final Iterable<RaceColumn> columns, final TimePoint timePoint) {
        return Optional.of(prepareWinBasedNetPoints(leaderboard, columns, timePoint));
    }
}
