package com.sap.sailing.domain.leaderboard.impl;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.Fleet;
import com.sap.sailing.domain.base.RaceColumn;

/**
 * Prepares the effective sporting ranks of one race, independently within each fleet, for reuse while
 * calculating a leaderboard. A single pass captures scores and fleet assignments, then each fleet is
 * sorted once. This replaces scanning the entire leaderboard for every sailor's rank or win decision.
 * Missing scores have no rank; scored but unassigned sailors form the same null-fleet group used by the
 * historical win callbacks. Fleet identity, rather than equality, determines membership.
 * <p>
 * The score comparator receives the original fractional points. An explicit tie comparator distinguishes
 * historical Kite's tracked-finishing-order fallback from the 2026 format's unresolved equal-score ties.
 * Both comparators must satisfy the ordering contract described by {@link IndependentRankingResult}.
 * For scores 2, 4, 4, the ranks are 1, 2, 2 and the latter sailors' worst ranks are 3. A unique leader has
 * best and worst rank 1; whether a penalty disqualifies that sailor from earning a win remains the
 * scoring scheme's responsibility. Such a penalty must not promote the next sailor into an invented win.
 * <p>
 * All callbacks run during construction; subsequent lookups only read completed private maps. Keep an
 * instance within one calculation and rebuild it after corrections, assignments or the time point change.
 */
public class FleetRaceRanking {
    private final Map<Competitor, Integer> bestRanks = new HashMap<>();
    private final Map<Competitor, Integer> worstRanks = new HashMap<>();

    public FleetRaceRanking(final Iterable<Competitor> population, final RaceColumn column,
            final Function<Competitor, Double> points, final Comparator<Double> scoreOrder,
            final Comparator<Competitor> tieOrder) {
        final Map<Fleet, List<Competitor>> fleets = new IdentityHashMap<>();
        final Map<Competitor, Double> scores = new HashMap<>();
        for (final Competitor competitor : population) {
            final Double score = points.apply(competitor);
            if (score != null) {
                scores.put(competitor, score);
                fleets.computeIfAbsent(column.getFleetOfCompetitor(competitor), ignored -> new ArrayList<>()).add(competitor);
            }
        }
        final Comparator<Competitor> order = (first, second) -> {
            final int scoreComparison = scoreOrder.compare(scores.get(first), scores.get(second));
            return scoreComparison == 0 ? tieOrder.compare(first, second) : scoreComparison;
        };
        for (final List<Competitor> members : fleets.values()) {
            final IndependentRankingResult result = new IndependentRankingResult(members, order);
            for (final Competitor competitor : members) {
                bestRanks.put(competitor, result.getBestRank(competitor));
                worstRanks.put(competitor, result.getWorstRank(competitor));
            }
        }
    }

    /** Returns the effective rank, or null when the sailor has no score in this race. */
    public Integer getBestRank(final Competitor competitor) {
        return bestRanks.get(competitor);
    }

    /** Returns the last position of the sporting tie, or null for a missing score. */
    public Integer getWorstRank(final Competitor competitor) {
        return worstRanks.get(competitor);
    }
}
