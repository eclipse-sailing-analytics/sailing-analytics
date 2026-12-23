package com.sap.sailing.domain.leaderboard.impl;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Supplier;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.leaderboard.Leaderboard;
import com.sap.sailing.domain.leaderboard.LeaderboardRankComparison;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingRule;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingPolicy;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingPolicyContext;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingRuleContext;
import com.sap.sailing.domain.leaderboard.RankingResultDefinition;
import com.sap.sailing.domain.leaderboard.ScoringScheme;
import com.sap.sailing.domain.tracking.WindLegTypeAndLegBearingAndORCPerformanceCurveCache;
import com.sap.sse.common.TimePoint;
import com.sap.sse.common.Util.Pair;

/**
 * Prepares comparison evidence and executes the immutable {@link LeaderboardRankingPolicy policy} supplied by a scoring
 * scheme. Rule implementation classes and their order are not selected here: independent bundles can contribute rules
 * through the exported {@link LeaderboardRankingRule} and {@link LeaderboardRankingRuleContext} interfaces.
 * {@link LeaderboardRankingPolicy} validates the fleet-preparation prerequisite before execution.
 * <p>
 * The same eager preparation and lazy Opening service are used by the legacy callback adapter. The methods implementing
 * the public context expose read-only views while preserving the distinction between the captured leaderboard and
 * comparison-time virtual access. They never reselect discards, recalculate cached points, or introduce a
 * comparator-independent cache.
 */
class ComposedLeaderboardTotalRankCalculation extends AbstractLeaderboardTotalRankCalculation implements LeaderboardRankingRuleContext {
    private final LeaderboardRankingPolicy policy;
    private final List<RaceColumn> selectedColumns;
    private final CalculationLocalRankingResults dependentResults = new CalculationLocalRankingResults();
    private final Map<RaceColumn, RankingResultDefinition<Optional<Map<Competitor, Integer>>>> winCounts;

    @Override
    public <T> T getResult(final RankingResultDefinition<T> definition) {
        return dependentResults.get(definition, this);
    }

    ComposedLeaderboardTotalRankCalculation(final Leaderboard leaderboard, final Supplier<Leaderboard> leaderboardAccessor,
            final TimePoint timePoint, final ScoringScheme scoringScheme, final boolean nullScoresAreBetter,
            final Iterable<RaceColumn> raceColumnsToConsider,
            final BiFunction<Competitor, RaceColumn, Double> totalPointsSupplier,
            final WindLegTypeAndLegBearingAndORCPerformanceCurveCache cache,
            final LeaderboardRankingPolicy policy, final LeaderboardRankingPolicyContext policyContext) {
        super(leaderboard, leaderboardAccessor, timePoint, scoringScheme, nullScoresAreBetter,
                raceColumnsToConsider, totalPointsSupplier, cache, /* readOnlyScoreLists */ true);
        this.policy = policy;
        this.selectedColumns = policyContext.getRaceColumns();
        final Map<RaceColumn, RankingResultDefinition<Optional<Map<Competitor, Integer>>>> definitions = new HashMap<>();
        for (final RaceColumn column : selectedColumns) {
            definitions.put(column, new RankingResultDefinition<>(context -> leaderboard.getScoringScheme()
                    .prepareWinCounts(leaderboard, column, timePoint, other -> getTotalPoints(other, column), cache)
                    .map(counts -> Collections.unmodifiableMap(new HashMap<>(counts)))));
        }
        winCounts = Collections.unmodifiableMap(definitions);
    }

    @Override
    Pair<Integer, Boolean> getNewNumberOfMedalRacesWon(final int previousWins, final boolean pendingReset,
            final Competitor competitor, final RaceColumn column) {
        final Optional<Map<Competitor, Integer>> prepared = getResult(winCounts.get(column));
        return prepared.isPresent()
                ? ScoringScheme.updateNumberOfMedalRacesWon(previousWins, pendingReset, column,
                        getTotalPoints(competitor, column), prepared.get().get(competitor))
                : super.getNewNumberOfMedalRacesWon(previousWins, pendingReset, competitor, column);
    }

    @Override
    public int getWinCount(final Competitor competitor, final RaceColumn column) {
        final Optional<Map<Competitor, Integer>> prepared;
        if (scoringScheme == leaderboard.getScoringScheme() && winCounts.containsKey(column)) {
            prepared = getResult(winCounts.get(column));
        } else {
            prepared = Optional.empty();
        }
        return prepared.isPresent() ? prepared.get().getOrDefault(competitor, /* defaultValue */ 0)
                : LeaderboardRankingRuleContext.super.getWinCount(competitor, column);
    }

    /**
     * Returns the first non-zero result unchanged, without invoking later rules. Returns zero if
     * every rule leaves the comparison undecided. The validated fleet preamble decides before any
     * other rule can consume evidence from an early-stopped preparation.
     */
    @Override
    int comparePreparedScores(final LeaderboardRankComparison comparison) {
        int result = 0;
        for (final LeaderboardRankingRule rule : policy.getRules()) {
            result = rule.compare(this, comparison);
            if (result != 0) {
                break;
            }
        }
        return result;
    }

    @Override
    public ScoringScheme getScoringScheme() {
        return scoringScheme;
    }

    @Override
    public boolean isNullScoresAreBetter() {
        return nullScoresAreBetter;
    }

    @Override
    public TimePoint getTimePoint() {
        return timePoint;
    }

    @Override
    public Leaderboard getCapturedLeaderboard() {
        return leaderboard;
    }

    @Override
    public List<RaceColumn> getRaceColumns() {
        return selectedColumns;
    }

    @Override
    public Double getTotalPoints(final Competitor competitor, final RaceColumn column) {
        return totalPointsCache.get(new Pair<>(competitor, column));
    }

    @Override
    public Double getNetPoints(final Competitor competitor, final RaceColumn column) {
        return getCachedNetPoints(competitor, column);
    }

    @Override
    public Set<RaceColumn> getDiscardedRaceColumns(final Competitor competitor) {
        return Collections.unmodifiableSet(discardedRaceColumnsPerCompetitor.get(competitor));
    }

    @Override
    public Map<Competitor, Integer> getOpeningSeriesRanks() {
        return Collections.unmodifiableMap(competitorsRankedByOpeningSeries.get());
    }

    @Override
    public WindLegTypeAndLegBearingAndORCPerformanceCurveCache getTrackingCache() {
        return cache;
    }

    @Override
    public int compareByStableDisplayOrder(final Competitor o1, final Competitor o2) {
        return compareByArbitraryButStableCriteria(o1, o2);
    }
}
