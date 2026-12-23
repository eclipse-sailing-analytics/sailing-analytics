package com.sap.sailing.domain.leaderboard.impl;

import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.common.ScoringSchemeType;
import com.sap.sailing.domain.leaderboard.Leaderboard;
import com.sap.sailing.domain.tracking.WindLegTypeAndLegBearingAndORCPerformanceCurveCache;
import com.sap.sse.common.TimePoint;
import com.sap.sse.common.Util;

/**
 * In this variant of the {@link HighPoint} scoring scheme, scoring by "better race" (sometimes referred to as a
 * "back run" where the races are sorted with best races first and the first difference is counted) is disabled, such
 * that even if the last race is not a medeal race, the last race score decides the ordering.
 * 
 * @author Axel Uhl (d043530)
 *
 */
public class HighPointLastBreaksTie extends HighPoint {
    private static final long serialVersionUID = -5338636946886101669L;

    @Override
    public int compareByBetterScore(final Competitor o1, final Iterable<Util.Pair<RaceColumn, Double>> o1Scores,
            final Competitor o2, final Iterable<Util.Pair<RaceColumn, Double>> o2Scores,
            final Iterable<RaceColumn> raceColumnsToConsider, final boolean nullScoresAreBetter, final TimePoint timePoint,
            final Leaderboard leaderboard, final Map<Competitor, Set<RaceColumn>> discardedRaceColumnsPerCompetitor,
            final BiFunction<Competitor, RaceColumn, Double> totalPointsSupplier,
            final WindLegTypeAndLegBearingAndORCPerformanceCurveCache cache) {
        return 0;
    }

    @Override
    public ScoringSchemeType getType() {
        return ScoringSchemeType.HIGH_POINT_LAST_BREAKS_TIE;
    }
}
