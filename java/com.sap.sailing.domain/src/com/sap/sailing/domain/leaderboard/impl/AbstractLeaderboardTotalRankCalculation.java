package com.sap.sailing.domain.leaderboard.impl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Supplier;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.Fleet;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.base.RaceColumnInSeries;
import com.sap.sailing.domain.base.Regatta;
import com.sap.sailing.domain.base.Series;
import com.sap.sailing.domain.leaderboard.Leaderboard;
import com.sap.sailing.domain.leaderboard.LeaderboardRankComparison;
import com.sap.sailing.domain.leaderboard.ScoringScheme;
import com.sap.sailing.domain.tracking.WindLegTypeAndLegBearingAndORCPerformanceCurveCache;
import com.sap.sse.common.TimePoint;
import com.sap.sse.common.Util;
import com.sap.sse.common.Util.Pair;
import com.sap.sse.common.util.NaturalComparator;

/**
 * Prepares the scores and fleet evidence shared by composed and legacy leaderboard ranking.
 * One instance belongs to one {@link LeaderboardTotalRankComparator}; eager total points and the
 * authoritative leaderboard discard decisions therefore have the same lifetime as that comparator.
 * Pair-dependent validity, deferred score resets and fleet precedence are evaluated afresh for every
 * comparison. A {@link LeaderboardRankComparison} holds that evidence without choosing a tie-breaking policy.
 * Subclasses consume it through {@link #comparePreparedScores(LeaderboardRankComparison)}.
 * <p>
 * The captured leaderboard is deliberately distinct from the virtual accessor: eager score preparation
 * and Opening Series ranking use the former, while the existing comparison hooks use the latter.
 * The accessor must not be invoked during construction.
 */
abstract class AbstractLeaderboardTotalRankCalculation implements LeaderboardTotalRankCalculation {
    final Leaderboard leaderboard;
    final ScoringScheme scoringScheme;
    private final Map<Util.Pair<Competitor, RaceColumn>, Double> netPointsCache;
    final Map<Util.Pair<Competitor, RaceColumn>, Double> totalPointsCache;
    final Map<Competitor, Set<RaceColumn>> discardedRaceColumnsPerCompetitor;
    final boolean nullScoresAreBetter;
    final TimePoint timePoint;
    final Iterable<RaceColumn> raceColumnsToConsider;
    final WindLegTypeAndLegBearingAndORCPerformanceCurveCache cache;
    private final NaturalComparator lastResortNaturalComparator;
    /** Composed rules receive read-only lists; legacy callbacks retain their historical mutable lists. */
    private final boolean readOnlyScoreLists;

    /**
     * An on-demand map of competitors with their opening series rank, 1-based.<p>
     *
     * Some scoring schemes that support medal series may need to break ties or determine promotions to
     * later rounds/stages based on the "opening series" results. The opening series then is considered
     * to contain all races excluding {@link RaceColumn#isMedalRace() medal races}.<p>
     *
     * On first request, the supplier sorts all competitors from the captured {@link #leaderboard} with the
     * comparator returned by {@link #scoringScheme}'s
     * {@link ScoringScheme#getOpeningSeriesRankComparator(Iterable, boolean, TimePoint, Leaderboard, BiFunction, WindLegTypeAndLegBearingAndORCPerformanceCurveCache)
     * getOpeningSeriesRankComparator(...)} method, passing this calculation's selected columns, null-score
     * preference, time point, captured leaderboard, total-points supplier and cache. The implementation in
     * {@link AbstractScoringSchemeImpl} selects the non-Medal columns and uses the same scoring scheme.
     * An override may instead return a comparator based on a different {@link ScoringScheme}, for example
     * to use ordinary {@link LowPoint} ranking for the Opening Series of a specialized Medal format.
     * This map records the resulting order as consecutive ranks starting at one; its ranking rules are
     * therefore those of the returned comparator, not necessarily those of the enclosing calculation.<p>
     *
     * When using this comparator in multiple comparisons, the opening series ranking may then be required
     * in many of these comparisons. It would be unnecessarily expensive to compute that ranking upon each
     * such comparison. Instead, once requested by this comparator, it is cached and can be re-used by later
     * comparisons performed by this comparator's {@link #compare(Competitor, Competitor)} method.<p>
     *
     * The implementation of the {@link Supplier} synchronizes on itself when {@link Supplier#get() asked}
     * for its value. If the opening series ranking has not been computed yet then this happens while
     * holding the supplier's monitor locked. This way, other threads waiting for the opening series
     * ranking will wait for the computation to complete. If the ranking has already been computed it
     * is returned immediately and the monitor is released quickly.
     */
    final Supplier<Map<Competitor, Integer>> competitorsRankedByOpeningSeries;

    private final Supplier<Leaderboard> leaderboardAccessor;

    AbstractLeaderboardTotalRankCalculation(final Leaderboard leaderboard, final Supplier<Leaderboard> leaderboardAccessor,
            final TimePoint timePoint, final ScoringScheme scoringScheme, final boolean nullScoresAreBetter,
            final Iterable<RaceColumn> raceColumnsToConsider,
            final BiFunction<Competitor, RaceColumn, Double> totalPointsSupplier,
            final WindLegTypeAndLegBearingAndORCPerformanceCurveCache cache, final boolean readOnlyScoreLists) {
        this.readOnlyScoreLists = readOnlyScoreLists;
        this.leaderboardAccessor = leaderboardAccessor;
        this.leaderboard = leaderboard;
        this.timePoint = timePoint;
        this.scoringScheme = scoringScheme;
        this.nullScoresAreBetter = nullScoresAreBetter;
        this.cache = cache;
        this.lastResortNaturalComparator = new NaturalComparator(/* caseSensitive */ true);
        netPointsCache = new HashMap<>();
        totalPointsCache = new HashMap<>();
        discardedRaceColumnsPerCompetitor = new HashMap<>();
        this.raceColumnsToConsider = raceColumnsToConsider;
        for (final Competitor competitor : leaderboard.getCompetitors()) {
            final Set<RaceColumn> discardedRaceColumns = leaderboard.getResultDiscardingRule().getDiscardedRaceColumns(
                    competitor, leaderboard, raceColumnsToConsider, timePoint, leaderboard.getScoringScheme());
            this.discardedRaceColumnsPerCompetitor.put(competitor, discardedRaceColumns);
            for (final RaceColumn raceColumn : raceColumnsToConsider) {
                final Pair<Competitor, RaceColumn> key = new Util.Pair<Competitor, RaceColumn>(competitor, raceColumn);
                final Double totalPoints = totalPointsSupplier.apply(competitor,  raceColumn);
                netPointsCache.put(key, leaderboard.getNetPoints(competitor, raceColumn, timePoint, discardedRaceColumns,
                        /* total points provider */ ()->totalPoints));
                totalPointsCache.put(key, totalPoints);
            }
        }
        competitorsRankedByOpeningSeries = new Supplier<Map<Competitor, Integer>>() {
            private volatile Map<Competitor, Integer> openingSeriesRanking = null;
            @Override
            public synchronized Map<Competitor, Integer> get() {
                if (openingSeriesRanking == null) {
                    final List<Competitor> result = Util.asList(leaderboard.getCompetitors());
                    Collections.sort(result, scoringScheme.getOpeningSeriesRankComparator(raceColumnsToConsider, nullScoresAreBetter, timePoint, leaderboard, totalPointsSupplier, cache));
                    openingSeriesRanking = new HashMap<>();
                    for (int i=0; i<result.size(); i++) {
                        openingSeriesRanking.put(result.get(i), i+1);
                    }
                }
                return openingSeriesRanking;
            }
        };
    }

    public final Leaderboard getLeaderboard() {
        return leaderboardAccessor.get();
    }

    @Override
    public int compare(final Competitor o1, final Competitor o2) {
        final List<Util.Pair<RaceColumn, Double>> o1Scores = new ArrayList<>();
        final List<Util.Pair<RaceColumn, Double>> o2Scores = new ArrayList<>();
        final List<Util.Pair<RaceColumn, Double>> o1TotalPoints = new ArrayList<>();
        final List<Util.Pair<RaceColumn, Double>> o2TotalPoints = new ArrayList<>();
        double o1ScoreSum = getLeaderboard().getCarriedPoints(o1);
        double o2ScoreSum = getLeaderboard().getCarriedPoints(o2);
        final List<Util.Pair<RaceColumn, Double>> o1ScoringMedalRaces = new ArrayList<>();
        final List<Util.Pair<RaceColumn, Double>> o2ScoringMedalRaces = new ArrayList<>();
        Double o1MedalRaceScoreSum = 0.0; // "blindly" adds them all up, regardless of "series starts with zero score"
        Double o2MedalRaceScoreSum = 0.0; // "blindly" adds them all up, regardless of "series starts with zero score"
        Double o1CarryForwardScoreInMedals = null;
        Double o2CarryForwardScoreInMedals = null;
        // When a column has isStartsWithZeroScore, the competitor's score only need to be reset to zero if from there on
        // the competitor scored in this or any subsequent columns
        boolean needToResetO1ScoreUponNextValidResult = false;
        boolean needToResetO2ScoreUponNextValidResult = false;
        // Once we have established the fleet of a competitor in a series the fleet ordering for that competitor in that series
        // cannot change anymore; if assigned to an ordered fleet, the ordering will have to remain unchanged throughout the fleet,
        // and if assigned to an unordered fleet (ordering==0) the only change may be a re-assignment to a different unordered
        // fleet but not to an ordered fleet. Therefore, once we know the fleet ordering for a competitor in a series for sure,
        // we don't have to bother computing it again. It can be cached. See also bug 3838.
        // The fleet stored here may not be the same fleet for the competitor for all columns in that series but
        // it is guaranteed to have equal ordering as all fleets that the competitor is assigned to within the key series.
        final Map<Series, Map<Competitor, Fleet>> fleetWithCorrectOrderingForCompetitorBySeries = new HashMap<>();
        int defaultFleetBasedComparisonResult = 0; // relevant if no authoritative fleet-based comparison result was determined; based on extreme fleet vs. no fleet comparison
        int numberOfMedalRacesWonO1 = 0;
        boolean clearNumberOfMedalRacesWonByO1UponNextValidMedalRaceScore = false;
        boolean clearNumberOfMedalRacesWonByO2UponNextValidMedalRaceScore = false;
        int numberOfMedalRacesWonO2 = 0;
        int zeroBasedIndexOfLastMedalSeriesInWhichO1Scored = -1;
        int zeroBasedIndexOfLastMedalSeriesInWhichO2Scored = -1;
        int preemptiveFleetComparisonResult = 0;
        columns: for (final RaceColumn raceColumn : raceColumnsToConsider) {
            needToResetO1ScoreUponNextValidResult = needToResetO1ScoreUponNextValidResult || raceColumn.isStartsWithZeroScore();
            needToResetO2ScoreUponNextValidResult = needToResetO2ScoreUponNextValidResult || raceColumn.isStartsWithZeroScore();
            final boolean o1ValidInNetScore = getLeaderboard().getScoringScheme().isValidInNetScore(getLeaderboard(), raceColumn, o1, timePoint);
            final boolean o2ValidInNetScore = getLeaderboard().getScoringScheme().isValidInNetScore(getLeaderboard(), raceColumn, o2, timePoint);
            final Double o1Score;
            if (o1ValidInNetScore) {
                final Pair<Competitor, RaceColumn> key = new Util.Pair<>(o1, raceColumn);
                o1Score = netPointsCache.get(key);
                if (o1Score != null) {
                    o1Scores.add(new Util.Pair<>(raceColumn, o1Score));
                    if (needToResetO1ScoreUponNextValidResult) {
                        o1ScoreSum = 0;
                        needToResetO1ScoreUponNextValidResult = false;
                    }
                    o1ScoreSum += o1Score;
                }
                final Double o1Total = totalPointsCache.get(key);
                if (o1Total != null) {
                    o1TotalPoints.add(new Util.Pair<>(raceColumn, o1Total));
                }
            } else {
                o1Score = null;
            }
            final Double o2Score;
            if (o2ValidInNetScore) {
                final Pair<Competitor, RaceColumn> key = new Util.Pair<Competitor, RaceColumn>(o2, raceColumn);
                o2Score = netPointsCache.get(key);
                if (o2Score != null) {
                    o2Scores.add(new Util.Pair<RaceColumn, Double>(raceColumn, o2Score));
                    if (needToResetO2ScoreUponNextValidResult) {
                        o2ScoreSum = 0;
                        needToResetO2ScoreUponNextValidResult = false;
                    }
                    o2ScoreSum += o2Score;
                }
                final Double o2Total = totalPointsCache.get(key);
                if (o2Total != null) {
                    o2TotalPoints.add(new Util.Pair<>(raceColumn, o2Total));
                }
            } else {
                o2Score = null;
            }
            if (o1ValidInNetScore && o2ValidInNetScore) {
                if (raceColumn.isMedalRace()) {
                    // only count the score for the medal race score if it wasn't a carry-forward column
                    if (!raceColumn.isCarryForward()) {
                        if (o1Score != null) {
                            o1MedalRaceScoreSum += o1Score;
                            o1ScoringMedalRaces.add(new Pair<>(raceColumn, o1Score));
                        }
                        if (o2Score != null) {
                            o2MedalRaceScoreSum += o2Score;
                            o2ScoringMedalRaces.add(new Pair<>(raceColumn, o2Score));
                        }
                    } else {
                        o1CarryForwardScoreInMedals = o1Score;
                        o2CarryForwardScoreInMedals = o2Score;
                    }
                    if (raceColumn instanceof RaceColumnInSeries && scoringScheme.isParticipatingInMedalRace(o1, o1Score, (RaceColumnInSeries) raceColumn, competitorsRankedByOpeningSeries)) {
                        zeroBasedIndexOfLastMedalSeriesInWhichO1Scored = getZeroBasedIndexOfSeries((RaceColumnInSeries) raceColumn);
                    }
                    if (raceColumn instanceof RaceColumnInSeries && scoringScheme.isParticipatingInMedalRace(o2, o2Score, (RaceColumnInSeries) raceColumn, competitorsRankedByOpeningSeries)) {
                        zeroBasedIndexOfLastMedalSeriesInWhichO2Scored = getZeroBasedIndexOfSeries((RaceColumnInSeries) raceColumn);
                    }
                    // similar to compareByFleet, however, tracking is not required; having medal race column points
                    // (tracked or manual) is sufficient
                    if (scoringScheme.isMedalWinAmountCriteria()) {
                        final Pair<Integer, Boolean> o1Result = getNewNumberOfMedalRacesWon(numberOfMedalRacesWonO1,
                                clearNumberOfMedalRacesWonByO1UponNextValidMedalRaceScore, o1, raceColumn);
                        final Pair<Integer, Boolean> o2Result = getNewNumberOfMedalRacesWon(numberOfMedalRacesWonO2,
                                clearNumberOfMedalRacesWonByO2UponNextValidMedalRaceScore, o2, raceColumn);
                        numberOfMedalRacesWonO1 = o1Result.getA();
                        clearNumberOfMedalRacesWonByO1UponNextValidMedalRaceScore = o1Result.getB();
                        numberOfMedalRacesWonO2 = o2Result.getA();
                        clearNumberOfMedalRacesWonByO2UponNextValidMedalRaceScore = o2Result.getB();
                    }
                }
                if (raceColumn.isTotalOrderDefinedByFleet()) {
                    final int preemptiveColumnResult;
                    final FleetComparisonResult compareByFleetResult = compareByFleet(raceColumn, o1, o2, fleetWithCorrectOrderingForCompetitorBySeries);
                    if (compareByFleetResult.getAuthoritativeFleetComparisonResult() != null) {
                        preemptiveColumnResult = compareByFleetResult.getAuthoritativeFleetComparisonResult();
                        defaultFleetBasedComparisonResult = 0;
                    } else {
                        if (defaultFleetBasedComparisonResult == 0) {
                            defaultFleetBasedComparisonResult = compareByFleetResult.getDefaultFleetComparisonResultBasedOnUnknownFleetAssignment();
                        }
                        preemptiveColumnResult = 0;
                    }
                    if (preemptiveColumnResult != 0) {
                        preemptiveFleetComparisonResult = preemptiveColumnResult;
                        break columns;
                    }
                }
            }
        }
        return comparePreparedScores(new LeaderboardRankComparisonImpl(o1,
                o2,
                preemptiveFleetComparisonResult,
                defaultFleetBasedComparisonResult,
                o1Scores,
                o1TotalPoints,
                o1ScoreSum,
                o1ScoringMedalRaces,
                o1MedalRaceScoreSum,
                o1CarryForwardScoreInMedals,
                o2Scores,
                o2TotalPoints,
                o2ScoreSum,
                o2ScoringMedalRaces,
                o2MedalRaceScoreSum,
                o2CarryForwardScoreInMedals,
                numberOfMedalRacesWonO1,
                numberOfMedalRacesWonO2,
                zeroBasedIndexOfLastMedalSeriesInWhichO1Scored,
                zeroBasedIndexOfLastMedalSeriesInWhichO2Scored,
                readOnlyScoreLists));
    }

    /**
     * Applies the ranking decisions to one pair's prepared evidence. A non-zero
     * {@link LeaderboardRankComparison#getPreemptiveFleetComparisonResult()} must decide immediately:
     * only that result and the competitor identities are then readable because column preparation may
     * have stopped early. All other evidence getters require a zero preemptive result.
     */
    abstract int comparePreparedScores(final LeaderboardRankComparison comparison);

    Pair<Integer, Boolean> getNewNumberOfMedalRacesWon(final int previousWins, final boolean pendingReset,
            final Competitor competitor, final RaceColumn column) {
        return leaderboard.getScoringScheme().getNewNumberOfMedalRacesWon(previousWins, pendingReset,
                leaderboard, competitor, column, timePoint,
                other -> totalPointsCache.get(new Pair<>(other, column)), cache);
    }

    private int getZeroBasedIndexOfSeries(final RaceColumnInSeries raceColumnInSeries) {
        final Series medalSeries = raceColumnInSeries.getSeries();
        return Util.indexOf(medalSeries.getRegatta().getSeries(), medalSeries);
    }

    final int compareByArbitraryButStableCriteria(final Competitor o1, final Competitor o2) {
        return lastResortNaturalComparator.compare(o1.getStableLastResortOrderingCriterion(), o2.getStableLastResortOrderingCriterion());
    }

    private static class FleetComparisonResult {
        /**
         * When both fleet assignments are known, their {@code fleet1.compareTo(fleet2)} result:
         * non-zero for a deciding fleet order, zero for equal fleet order, including distinct fleets
         * with equal ordering. Null means at least one assignment is unknown. A non-zero value stops
         * preparation; any non-null value clears the retained provisional result. See
         * {@link DefaultLeaderboardRankingRules#AUTHORITATIVE_FLEETS} for resolution order and cache scope.
         */
        private final Integer authoritativeFleetComparisonResult;

        /**
         * This column's provisional result: when exactly one assignment is known and the column has
         * another fleet comparing unequal to it, prefer the known assignment (-1 if it is competitor
         * 1's, +1 if competitor 2's); otherwise zero. The known fleet need not be an extreme fleet.
         * How this candidate updates the retained result, including clearing on a later authoritative
         * equality, is specified by {@link DefaultLeaderboardRankingRules#PROVISIONAL_FLEETS}.
         */
        private final int defaultFleetComparisonResultBasedOnUnknownFleetAssignment;

        public FleetComparisonResult(final Integer authoritativeFleetComparisonResult,
                final int defaultFleetComparisonResultBasedOnUnknownFleetAssignment) {
            super();
            this.authoritativeFleetComparisonResult = authoritativeFleetComparisonResult;
            this.defaultFleetComparisonResultBasedOnUnknownFleetAssignment = defaultFleetComparisonResultBasedOnUnknownFleetAssignment;
        }

        public Integer getAuthoritativeFleetComparisonResult() {
            return authoritativeFleetComparisonResult;
        }

        public int getDefaultFleetComparisonResultBasedOnUnknownFleetAssignment() {
            return defaultFleetComparisonResultBasedOnUnknownFleetAssignment;
        }
    }

    private FleetComparisonResult compareByFleet(final RaceColumn raceColumn, final Competitor o1, final Competitor o2,
            final Map<Series, Map<Competitor, Fleet>> fleetWithCorrectOrderingForCompetitorBySeries) {
        final Fleet o1f = getAFleetWithCorrectOrderingOfCompetitorFromCacheOrRaceColumnAndCache(raceColumn, o1, fleetWithCorrectOrderingForCompetitorBySeries);
        final Fleet o2f = getAFleetWithCorrectOrderingOfCompetitorFromCacheOrRaceColumnAndCache(raceColumn, o2, fleetWithCorrectOrderingForCompetitorBySeries);
        // If both memberships are known, their fleet comparison is authoritative, including equality.
        // Example: Gold precedes Silver regardless of accumulated points; see AUTHORITATIVE_FLEETS.
        final FleetComparisonResult result;
        if (o1f != null) {
            if (o2f != null) {
                result = new FleetComparisonResult(o1f.compareTo(o2f),
                        /* defaultFleetComparisonResultBasedOnUnknownFleetAssignment */ 0);
            } else {
                // Favor o1's known assignment if the column contains any differently ordered fleet.
                result = new FleetComparisonResult(/* authoritativeFleetComparisonResult */ null, extremeFleetComparison(raceColumn, o1f));
            }
        } else if (o2f != null) {
            // Favor o2's known assignment under the same condition, reversing the sign for argument position.
            result = new FleetComparisonResult(/* authoritativeFleetComparisonResult */ null, -extremeFleetComparison(raceColumn, o2f));
        } else {
            result = new FleetComparisonResult(/* authoritativeFleetComparisonResult */ null,
                    /* defaultFleetComparisonResultBasedOnUnknownFleetAssignment */ 0);
        }
        return result;
    }

    /**
     * Reuses a known fleet for this competitor within this pair comparison, keyed by the column's
     * {@link Series} in its {@link Regatta}, or null for a column without a Series. The domain
     * assumption is that the competitor's fleet ordering stays constant within that scope; the
     * cached fleet object need not be the exact assignment in every column. This is not a
     * comparator-lifetime cache.
     * <p>
     * If no fleet is cached, {@link #getFleetOfCompetitorInRaceColumn(RaceColumn, Competitor)} scans
     * the column's fleets in iteration order and chooses the first whose comparison-time leaderboard
     * membership contains the competitor. Known assignments are cached; an unknown assignment is
     * not cached and may be resolved at a later eligible column. See
     * {@link DefaultLeaderboardRankingRules#AUTHORITATIVE_FLEETS}.
     */
    private Fleet getAFleetWithCorrectOrderingOfCompetitorFromCacheOrRaceColumnAndCache(final RaceColumn raceColumn, final Competitor competitor,
            final Map<Series, Map<Competitor, Fleet>> fleetWithCorrectOrderingForCompetitorBySeries) {
        Fleet fleetWithCorrectOrdering = null;
        final Series series;
        if (raceColumn instanceof RaceColumnInSeries) {
            series = ((RaceColumnInSeries) raceColumn).getSeries();
        } else {
            series = null;
        }
        final Map<Competitor, Fleet> fleetForCompetitorInSeries = fleetWithCorrectOrderingForCompetitorBySeries.get(series);
        if (fleetForCompetitorInSeries != null && fleetForCompetitorInSeries.containsKey(competitor)) {
            fleetWithCorrectOrdering = fleetForCompetitorInSeries.get(competitor);
        }
        if (fleetWithCorrectOrdering == null) {
            fleetWithCorrectOrdering = getFleetOfCompetitorFromRaceColumnAndCache(raceColumn, competitor,
                    fleetWithCorrectOrderingForCompetitorBySeries, series, fleetForCompetitorInSeries);
        }
        return fleetWithCorrectOrdering;
    }

    private Fleet getFleetOfCompetitorInRaceColumn(final RaceColumn raceColumn, final Competitor competitor) {
        Fleet result = null;
        for (final Fleet fleet : raceColumn.getFleets()) {
            if (Util.contains(getLeaderboard().getAllCompetitors(raceColumn, fleet), competitor)) {
                result = fleet;
                break;
            }
        }
        return result;
    }
    private Fleet getFleetOfCompetitorFromRaceColumnAndCache(final RaceColumn raceColumn, final Competitor competitor,
            final Map<Series, Map<Competitor, Fleet>> orderedFleetsForCompetitorsBySeries, final Series series,
            Map<Competitor, Fleet> fleetForCompetitorInSeries) {
        final Fleet fleetWithCorrectOrdering = getFleetOfCompetitorInRaceColumn(raceColumn, competitor);
        if (fleetWithCorrectOrdering != null) {
            if (fleetForCompetitorInSeries == null) {
                fleetForCompetitorInSeries = new HashMap<>();
                orderedFleetsForCompetitorsBySeries.put(series, fleetForCompetitorInSeries);
            }
            fleetForCompetitorInSeries.put(competitor, fleetWithCorrectOrdering);
        }
        return fleetWithCorrectOrdering;
    }

    /**
     * Returns -1 exactly when the column contains a different fleet object that compares either
     * less or greater than {@code fleet}; returns zero otherwise. Despite the historical name,
     * it neither tests whether {@code fleet} is extreme nor distinguishes best from worst. The
     * caller reverses the sign if the known fleet belongs to the second comparison argument.
     * See {@link DefaultLeaderboardRankingRules#PROVISIONAL_FLEETS} for the complete decision contract.
     */
    private int extremeFleetComparison(final RaceColumn raceColumn, final Fleet fleet) {
        boolean greaterFleetExists = false;
        boolean lesserFleetExists = false;
        boolean othersExist = false;
        for (final Fleet f : raceColumn.getFleets()) {
            if (f != fleet) {
                othersExist = true;
                greaterFleetExists = greaterFleetExists || f.compareTo(fleet) > 0;
                lesserFleetExists = lesserFleetExists || f.compareTo(fleet) < 0;
            }
        }
        final int result;
        if (othersExist && (greaterFleetExists || lesserFleetExists)) {
            result = -1; // the competitor with no fleet is considered worse than a competitor in one of the ranked fleets
        } else {
            result = 0;
        }
        return result;
    }

    /** Returns an eagerly prepared net value without exposing the mutable cache to ranking rules. */
    final Double getCachedNetPoints(final Competitor competitor, final RaceColumn column) {
        return netPointsCache.get(new Pair<>(competitor, column));
    }
}
