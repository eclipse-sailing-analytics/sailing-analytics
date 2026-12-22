package com.sap.sailing.domain.leaderboard.impl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Predicate;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.leaderboard.Leaderboard;
import com.sap.sailing.domain.leaderboard.ScoringScheme;
import com.sap.sailing.domain.tracking.WindLegTypeAndLegBearingAndORCPerformanceCurveCache;
import com.sap.sse.common.TimePoint;

/**
 * Selects the valid chronological prefix of a first-to-win stage. Manually entered carry columns
 * contribute credits but cannot by themselves complete a sailed stage. After each race, all entrants'
 * wins are evaluated before deciding whether the target has been reached; iteration or display order
 * therefore cannot choose a winner in an unresolved simultaneous-target case. Later columns are excluded
 * from both win totals and reverse-race ties, even if an administrator has entered results there.
 * <p>
 * The caller owns stage membership, race validity and win recognition. Supply only applicable columns,
 * with credits preceding the races, and the original stage population. This helper does not abandon
 * races, award credits, infer closure from missing data, or change historical schemes' scope policies.
 */
public class FirstToWinRaceScope {
    private FirstToWinRaceScope() {
    }

    public static List<RaceColumn> select(final Iterable<? extends RaceColumn> columns,
            final Predicate<RaceColumn> carryColumn, final int target, final ScoringScheme scheme,
            final Leaderboard leaderboard, final BiFunction<Competitor, RaceColumn, Double> points,
            final TimePoint timePoint, final WindLegTypeAndLegBearingAndORCPerformanceCurveCache cache) {
        return select(columns, carryColumn, target, leaderboard.getCompetitors(), points,
                (competitor, column) -> scheme.getWinCount(leaderboard, competitor, column,
                        points.apply(competitor, column), timePoint, other -> points.apply(other, column), cache));
    }

    /** Uses calculation-local win evidence without repeating winner recognition for every prefix comparison. */
    public static List<RaceColumn> select(final Iterable<? extends RaceColumn> columns,
            final Predicate<RaceColumn> carryColumn, final int target, final Iterable<Competitor> population,
            final BiFunction<Competitor, RaceColumn, Double> points,
            final BiFunction<Competitor, RaceColumn, Integer> winCount) {
        if (target < 1) {
            throw new IllegalArgumentException("A win target must be positive");
        }
        final List<RaceColumn> selected = new ArrayList<>();
        final Map<Competitor, Integer> wins = new HashMap<>();
        for (final Competitor competitor : population) {
            wins.put(competitor, /* value */ 0);
        }
        for (final RaceColumn column : columns) {
            selected.add(column);
            boolean targetReached = false;
            for (final Map.Entry<Competitor, Integer> entry : wins.entrySet()) {
                final Competitor competitor = entry.getKey();
                final Double score = points.apply(competitor, column);
                entry.setValue(entry.getValue() + winCount.apply(competitor, column));
                targetReached |= score != null && entry.getValue() >= target;
            }
            if (!carryColumn.test(column) && targetReached) {
                break;
            }
        }
        return Collections.unmodifiableList(selected);
    }
}
