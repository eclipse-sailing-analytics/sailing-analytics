package com.sap.sailing.domain.leaderboard.impl;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.leaderboard.RankingPolicy;
import com.sap.sailing.domain.leaderboard.RankingPolicyContext;
import com.sap.sailing.domain.leaderboard.RankingRuleContext;

/**
 * A display-free sporting result over an original population. Pair decisions are materialized before
 * publication, so subsequent promotion and tie-breaking requests consume the same evidence. A rank is
 * represented by bounds: the best possible rank counts strictly better competitors, and the worst also
 * counts undecided opponents. This preserves unresolved cutoff ties without assigning promotion by name.
 * It does not claim that floating-point tolerance defines transitive equivalence classes.
 * <p>
 * {@link #qualification} starts a distinct LowPoint calculation over the supplied columns. The original
 * leaderboard still owns population, carried points, scoring factors and discard pools; discards are
 * selected over that independent scope, rather than borrowed from the overall elimination result or
 * flattened across structural Series. Total points reuse the owning calculation's effective-score snapshot.
 */
public class IndependentRankingResult implements Comparator<Competitor> {
    private final Map<Competitor, Integer> indices;
    private final int[][] decisions;
    private final int[] bestRanks;
    private final int[] worstRanks;

    public IndependentRankingResult(final Iterable<Competitor> population, final Comparator<Competitor> comparator) {
        final List<Competitor> entries = new ArrayList<>();
        population.forEach(entries::add);
        final Map<Competitor, Integer> mutableIndices = new HashMap<>();
        decisions = new int[entries.size()][entries.size()];
        bestRanks = new int[entries.size()];
        worstRanks = new int[entries.size()];
        for (int first = 0; first < entries.size(); first++) {
            mutableIndices.put(entries.get(first), first);
            bestRanks[first] = 1;
            worstRanks[first] = 1;
            for (int second = 0; second < entries.size(); second++) {
                final int decision = first == second ? 0 : Integer.signum(comparator.compare(entries.get(first), entries.get(second)));
                decisions[first][second] = decision;
                if (decision > 0) {
                    bestRanks[first]++;
                }
                if (first != second && decision >= 0) {
                    worstRanks[first]++;
                }
            }
        }
        indices = Collections.unmodifiableMap(mutableIndices);
    }

    /** Builds independent complete A8 Qualification without any terminal display-name decision. */
    public static IndependentRankingResult qualification(final RankingRuleContext context, final List<RaceColumn> columns) {
        final RankingPolicy policy = new RankingPolicy(Arrays.asList(
                DefaultLeaderboardRankingRules.AUTHORITATIVE_FLEETS,
                DefaultLeaderboardRankingRules.PROVISIONAL_FLEETS,
                DefaultLeaderboardRankingRules.PARTICIPATION,
                DefaultLeaderboardRankingRules.TOTAL_POINTS,
                DefaultLeaderboardRankingRules.OVERALL_BEST_SCORES,
                DefaultLeaderboardRankingRules.LAST_RACE));
        final RankingPolicyContext selection = new RankingPolicyContext(context.getCapturedLeaderboard(), columns,
                context.getTimePoint(), context.isNullScoresAreBetter());
        final ComposedLeaderboardTotalRankCalculation calculation = new ComposedLeaderboardTotalRankCalculation(
                context.getCapturedLeaderboard(), context::getCapturedLeaderboard, context.getTimePoint(),
                context.getScoringScheme(), context.isNullScoresAreBetter(), columns, context::getTotalPoints,
                context.getTrackingCache(), policy, selection);
        return new IndependentRankingResult(context.getCapturedLeaderboard().getCompetitors(), calculation::compare);
    }

    @Override
    public int compare(final Competitor first, final Competitor second) {
        return decisions[indices.get(first)][indices.get(second)];
    }

    public int getBestRank(final Competitor competitor) {
        return bestRanks[indices.get(competitor)];
    }

    public boolean contains(final Competitor competitor) {
        return indices.containsKey(competitor);
    }

    public int getWorstRank(final Competitor competitor) {
        return worstRanks[indices.get(competitor)];
    }
}
