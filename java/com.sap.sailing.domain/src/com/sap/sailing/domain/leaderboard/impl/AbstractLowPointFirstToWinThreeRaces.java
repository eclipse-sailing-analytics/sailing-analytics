package com.sap.sailing.domain.leaderboard.impl;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Logger;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.Fleet;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.base.Regatta;
import com.sap.sailing.domain.base.Series;
import com.sap.sailing.domain.common.MaxPointsReason;
import com.sap.sailing.domain.common.ScoringSchemeType;
import com.sap.sailing.domain.leaderboard.Leaderboard;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingPolicy;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingPolicyContext;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingRule;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingRuleContext;
import com.sap.sailing.domain.leaderboard.RankingResultDefinition;
import com.sap.sailing.domain.leaderboard.NumberOfCompetitorsInLeaderboardFetcher;
import com.sap.sailing.domain.leaderboard.RegattaLeaderboard;
import com.sap.sailing.domain.leaderboard.ScoringScheme;
import com.sap.sailing.domain.leaderboard.caching.LeaderboardDTOCalculationReuseCache;
import com.sap.sailing.domain.tracking.WindLegTypeAndLegBearingAndORCPerformanceCurveCache;
import com.sap.sse.common.TimePoint;
import com.sap.sse.common.Util;
import com.sap.sse.common.Util.Pair;

/**
 * Similar to {@link LowPointFirstToWinTwoRaces}, but three races are needed to win. If the regatta has one or more
 * medal series then in those medal series the wins are counted as the primary ordering criterion. If such a medal
 * series starts with a non-discardable carry column then the meaning of that column is changed to mean a number of wins
 * carried into the series. For example, in the 2024 Olympic kite format the winner of the opening series carries two
 * wins, the competitor ranking second at the end of the opening series one win into the grand final which is to be
 * represented as a second medal series following a first semi-final medal series; and boats ranking third and fourth
 * after the opening series carry two wins into the semi-final medal series, and boats ranking fifth and sixth after the
 * opening series carry one win each into the semi-final medal series.
 * <p>
 *
 * Competitors that score in a later medal series are considered better than those that don't (promotion / elimination
 * scheme).
 * <p>
 *
 * Those carried wins are added to the
 * {@link #isWin(Leaderboard, Competitor, RaceColumn, TimePoint, Function, WindLegTypeAndLegBearingAndORCPerformanceCurveCache)
 * wins} achieved in the medal series. More wins rank better. Equal numbers of races won make the score in the last race
 * in that series the first tie-breaker. Note that "last race" can be different races in case of multiple fleets in that
 * medal series, such as in a semi-final medal series split into fleets A and B. Should the tie not be resolved this
 * way, the next and last tie-breaking criterion is the opening series rank where the "opening series" is comprised of
 * all {@link Series} preceding any {@link Series#isMedal() medal series} and may itself consist of more than one
 * {@link Series} object, such as a "Qualification" and a "Final" series in case the fleet is split.
 * <p>
 *
 * When a medal series is specified to {@link Series#isStartsWithZeroScore() start with zero scores} then this is also
 * applied to the number of wins counted so far. Therefore, if a second medal series follows a first medal series and
 * the second medal series has {@link Series#isStartsWithZeroScore()} set to {@code true} then the wins start counting
 * with zero, then a {@link Series#isFirstColumnNonDiscardableCarryForward() carry column} will be interpreted to hold
 * the number of wins carried into this series, and further wins will be added to that.
 * <p>
 *
 * This scoring scheme changes the definition of the net points sum for all medal series participants to equal the
 * number of wins, considering the {@link Series#isStartsWithZeroScore()} and the wins carried over into the series as
 * specified by {@link Series#isFirstColumnNonDiscardableCarryForward()}.<p>
 *
 * The penalty score calculation for an {@link MaxPointsReason#STP STP} IRM code is changed: instead of adding 1.0 to
 * the score from tracking, this scoring scheme adds 1.1. This shall help avoid ties, particularly when it comes to
 * deciding a race's winner which shall happen based on lowest score (<em>not</em> score equaling 1.0) now.
 * <p>
 * This reusable base retains legacy ranking and single-competitor calculation by default. Its protected
 * policy and preparation helpers do not opt a subclass in merely through inheritance. Concrete presets
 * such as {@link LowPointFirstToWinThreeRaces} and {@link LowPointFirstToWinThreeRacesA82Only} select those
 * helpers explicitly; {@link LowPoint2026OlympicKiteAndIQFoil} supplies its different stage and win rules.
 */
public abstract class AbstractLowPointFirstToWinThreeRaces extends AbstractLowPoint {
    private static final long serialVersionUID = 4645802642692958030L;
    private static final Logger logger = Logger.getLogger(AbstractLowPointFirstToWinThreeRaces.class.getName());

    protected Optional<LeaderboardRankingPolicy> createWinBasedLeaderboardRankingPolicy(final LeaderboardRankingPolicyContext context) {
        final Map<Integer, RankingResultDefinition<Comparator<Competitor>>> heats = new HashMap<>();
        if (context.getLeaderboard() instanceof RegattaLeaderboard) {
            int index = 0;
            for (final Series series : ((RegattaLeaderboard) context.getLeaderboard()).getRegatta().getSeries()) {
                if (series.isMedal()) {
                    heats.put(index, new RankingResultDefinition<>(calculation -> prepareHeatComparison(calculation, series)));
                }
                index++;
            }
        }
        final LeaderboardRankingRule heatRule = (calculation, scores) -> {
            final RankingResultDefinition<Comparator<Competitor>> heat = heats.get(
                    scores.getZeroBasedIndexOfLastMedalSeriesInWhichO1Scored());
            return heat == null ? 0 : calculation.getResult(heat).compare(scores.getO1(), scores.getO2());
        };
        final RankingResultDefinition<LeaderboardTotalRankComparator> opening = openingResult();
        final LeaderboardRankingRule fallback = (calculation, scores) -> hasMedalScores(scores.getO1TotalPoints())
                ? calculation.getResult(opening).compare(scores.getO1(), scores.getO2())
                : EliminationLeaderboardRankingRules.STAGE_FALLBACK_OR_BEST_SCORES.compare(calculation, scores);
        return Optional.of(new LeaderboardRankingPolicy(Arrays.asList(
            DefaultLeaderboardRankingRules.AUTHORITATIVE_FLEETS,
            EliminationLeaderboardRankingRules.LEGACY_REACHED_STAGE,
            DefaultLeaderboardRankingRules.PROVISIONAL_FLEETS,
            EliminationLeaderboardRankingRules.OPENING_POINTS,
            heatRule,
            fallback,
            DefaultLeaderboardRankingRules.LAST_RACE,
            DefaultLeaderboardRankingRules.STABLE_DISPLAY_ORDER)));
    }

    /**
     * Keeps the historical full-Series heat scope and sequential positions, but sorts each heat only
     * once when cross-heat positions are first needed. Same-heat comparisons do not request those ranks.
     * Opening remains a separate lazy result and is requested only by an actual tie. All definitions
     * belong to this calculation; the public legacy callback remains available to subclasses of this base.
     */
    private Comparator<Competitor> prepareHeatComparison(final LeaderboardRankingRuleContext context, final Series series) {
        final RaceColumn firstRace = Util.first(Util.filter(series.getRaceColumns(), column -> !column.isCarryForward()));
        final RankingResultDefinition<LeaderboardTotalRankComparator> opening = openingResult();
        final Comparator<Competitor> fallback = (first, second) -> context.getResult(opening).compare(first, second);
        final Comparator<Competitor> inHeat = (first, second) -> WinBasedStageRanking.compare(first, second, competitor -> {
            int wins = 0;
            for (final RaceColumn column : series.getRaceColumns()) {
                wins += context.getWinCount(competitor, column);
            }
            return wins;
        }, series.getRaceColumns(), context::getTotalPoints, (firstScore, secondScore) -> {
            assert Util.stream(series.getRaceColumns())
                    .allMatch(column -> column.getFleetOfCompetitor(first) == column.getFleetOfCompetitor(second));
            return getScoreComparator(context.isNullScoresAreBetter()).compare(firstScore, secondScore);
        }, fallback);
        final RankingResultDefinition<Map<Competitor, Integer>> positions = new RankingResultDefinition<>(calculation -> {
            final Map<Competitor, Integer> result = new HashMap<>();
            for (final Fleet fleet : firstRace.getFleets()) {
                final List<Competitor> members = new ArrayList<>();
                firstRace.getAllCompetitors(fleet).forEach(members::add);
                members.sort(inHeat);
                for (int index = 0; index < members.size(); index++) {
                    result.put(members.get(index), index + 1);
                }
            }
            return result;
        });
        return (first, second) -> HeatStageRanking.comparePrepared(first, second, firstRace::getFleetOfCompetitor,
                competitor -> context.getResult(positions).getOrDefault(competitor, /* defaultValue */ 0),
                inHeat, fallback, (unassigned, assigned) -> logger.warning("Competitor " + unassigned.getName()
                        + " has a score in medal series " + series.getName()
                        + " but is not assigned to a fleet; ranking worse than " + assigned.getName()));
    }

    private RankingResultDefinition<LeaderboardTotalRankComparator> openingResult() {
        return new RankingResultDefinition<>(calculation -> getOpeningSeriesRankComparator(calculation.getRaceColumns(),
                calculation.isNullScoresAreBetter(), calculation.getTimePoint(), calculation.getCapturedLeaderboard(),
                calculation::getTotalPoints, calculation.getTrackingCache()));
    }

    @Override
    public ScoringSchemeType getType() {
        return ScoringSchemeType.LOW_POINT_FIRST_TO_WIN_THREE_RACES;
    }

    /**
     * We cannot simply go by the number of medal races won because during the semi-final medal series which is split
     * into two fleets the competitors are not ranked across these fleets based on wins but first within their fleet
     * based on wins, then based on last race, second-to-last, ..., and then lastly by the opening series rank, and only
     * then are the two semi-final fleets merged one by one, with two equal ranks in fleets A/B decided based on the
     * opening series rank again. This all happens in
     * {@link #compareByLastMedalRacesCriteria(Competitor, Iterable, Competitor, Iterable, boolean, Leaderboard, Iterable, BiFunction, WindLegTypeAndLegBearingAndORCPerformanceCurveCache, TimePoint, int, int, int)}.
     * Yet, we have to respond with {@code true} here in order to <em>count</em> the medal races won. We will then
     * ignore that result in {@link #compareByMedalRacesWon(int, int)} and instead do it all in
     * {@link #compareByLastMedalRacesCriteria(Competitor, Iterable, Competitor, Iterable, boolean, Leaderboard, Iterable, BiFunction, WindLegTypeAndLegBearingAndORCPerformanceCurveCache, TimePoint, int, int, int)}.
     */
    @Override
    public boolean isMedalWinAmountCriteria() {
        return true;
    }

    /**
     * Prepares the historical Medal win definition for a whole race: carried values count as wins,
     * and sailed races use fleet-local ranks with tracked rank resolving equal points. Concrete
     * presets expose this helper through {@link #prepareWinCounts}; the base keeps its empty default.
     */
    protected Map<Competitor, Integer> prepareMedalWinCounts(final Leaderboard leaderboard,
            final RaceColumn column, final TimePoint timePoint, final Function<Competitor, Double> points,
            final WindLegTypeAndLegBearingAndORCPerformanceCurveCache cache) {
        final Map<Competitor, Integer> counts = new HashMap<>();
        if (column.isCarryForward()) {
            for (final Competitor competitor : leaderboard.getCompetitors()) {
                final Double score = points.apply(competitor);
                counts.put(competitor, score == null ? 0 : score.intValue());
            }
        } else {
            final Map<Competitor, Integer> trackedRanks = new HashMap<>();
            final FleetRaceRanking ranks = new FleetRaceRanking(leaderboard.getCompetitors(), column, points,
                    getScoreComparator(/* nullScoresAreBetter */ false), Comparator.comparingInt((final Competitor competitor) ->
                            trackedRanks.computeIfAbsent(competitor,
                                    (final Competitor sailor) -> leaderboard.getTrackedRank(sailor, column, timePoint, cache))));
            for (final Competitor competitor : leaderboard.getCompetitors()) {
                counts.put(competitor, Integer.valueOf(/* i */ 1).equals(ranks.getBestRank(competitor)) ? 1 : 0);
            }
        }
        return counts;
    }

    /**
     * Captures race winners once for a displayed total calculation while retaining fractional carry
     * values and authoritative discards. Concrete presets select this helper through
     * {@link #prepareNetPoints}; subclasses customizing those semantics may retain the legacy default.
     */
    protected Function<Competitor, Double> prepareWinBasedNetPoints(final AbstractSimpleLeaderboardImpl leaderboard,
            final Iterable<RaceColumn> columns, final TimePoint timePoint) {
        final Map<RaceColumn, Map<Competitor, Integer>> wins = prepareDisplayWins(leaderboard, columns, timePoint);
        return (final Competitor competitor) -> ScoringScheme.sumNetPoints(this, leaderboard, competitor, columns,
                timePoint, (final RaceColumn column, final Set<RaceColumn> discards) -> getPreparedDisplayContribution(
                        leaderboard, competitor, column, timePoint, discards, wins));
    }

    /** Captures each win-based race once per display request; carry values are deliberately left unconverted. */
    protected Map<RaceColumn, Map<Competitor, Integer>> prepareDisplayWins(final AbstractSimpleLeaderboardImpl leaderboard,
            final Iterable<RaceColumn> columns, final TimePoint timePoint) {
        final Map<RaceColumn, Map<Competitor, Integer>> result = new HashMap<>();
        final LeaderboardDTOCalculationReuseCache cache = new LeaderboardDTOCalculationReuseCache(timePoint);
        for (final RaceColumn column : columns) {
            if (isWinBasedColumn(leaderboard, column) && !column.isCarryForward()) {
                result.put(column, prepareWinCounts(leaderboard, column, timePoint,
                        competitor -> leaderboard.getTotalPoints(competitor, column, timePoint, cache), cache).get());
            }
        }
        return result;
    }

    protected Double getPreparedDisplayContribution(final AbstractSimpleLeaderboardImpl leaderboard,
            final Competitor competitor, final RaceColumn column, final TimePoint timePoint,
            final Set<RaceColumn> discardedColumns, final Map<RaceColumn, Map<Competitor, Integer>> wins) {
        final Double net = leaderboard.getNetPoints(competitor, column, timePoint, discardedColumns);
        final Double result;
        if (net == null || !wins.containsKey(column)) {
            result = net;
        } else {
            result = wins.get(column).getOrDefault(competitor, /* defaultValue */ 0).doubleValue();
        }
        return result;
    }

    /**
     * Always returns {@code 0}; the heavy lifting is done by
     * {@link #compareByLastMedalRacesCriteria(Competitor, Iterable, Competitor, Iterable, boolean, Leaderboard, Iterable, BiFunction, WindLegTypeAndLegBearingAndORCPerformanceCurveCache, TimePoint, int, int, int)}.
     */
    @Override
    public int compareByMedalRacesWon(int numberOfMedalRacesWonO1, int numberOfMedalRacesWonO2) {
        return 0;
    }

    /**
     * Assumes that {@code o1} and {@code o2} participated and scored in the same number of medal series and compares
     * the two competitors with each other. If they both compete in the same fleet in their last medal series, first their
     * number of wins (including the carried-forward wins), then the scores in the last, last-but-one, etc. races until a
     * difference is found, and if no difference is found that way, by the opening series rank.<p>
     *
     * Should the competitors have competed in different fleets in the same medal series (like the A/B fleets of
     * the semi-final stage) then first compute and compare their rank within their fleet by the criteria stated
     * above, and if they both ranked equally well in their respective fleet, compare by their opening series rank.
     */
    @Override
    public int compareByLastMedalRacesCriteria(final Competitor o1, final Iterable<Pair<RaceColumn, Double>> o1Scores, final Competitor o2,
            final Iterable<Pair<RaceColumn, Double>> o2Scores, final boolean nullScoresAreBetter, final Leaderboard leaderboard,
            final Iterable<RaceColumn> raceColumnsToConsider,
            final BiFunction<Competitor, RaceColumn, Double> totalPointsSupplier, final WindLegTypeAndLegBearingAndORCPerformanceCurveCache cache,
            final TimePoint timePoint, final int zeroBasedIndexOfLastMedalSeriesInWhichBothScored, final int numberOfMedalRacesWonO1, final int numberOfMedalRacesWonO2) {
        final int result;
        if (zeroBasedIndexOfLastMedalSeriesInWhichBothScored < 0) {
            result = 0; // neither scored in a medal series, so nothing to compare
        } else {
            if (!(leaderboard instanceof RegattaLeaderboard)) {
                result = 0;
            } else {
                final Regatta regatta = ((RegattaLeaderboard) leaderboard).getRegatta();
                final Series medalSeriesInWhichBothScored = Util.get(regatta.getSeries(), zeroBasedIndexOfLastMedalSeriesInWhichBothScored);
                assert medalSeriesInWhichBothScored.isMedal();
                final RaceColumn firstNonCarryRaceColumnInMedalSeries = Util.first(Util.filter(medalSeriesInWhichBothScored.getRaceColumns(),
                        rc->!rc.isCarryForward()));
                // pass on the totalPointsSupplier coming from the caller, most likely a LeaderboardTotalRankComparator,
                // to speed up / save the total points (re-)calculation
                final Supplier<LeaderboardTotalRankComparator> openingSeriesTotalRankComparator =
                        ()->getOpeningSeriesRankComparator(raceColumnsToConsider, nullScoresAreBetter, timePoint, leaderboard, totalPointsSupplier, cache);
                result = HeatStageRanking.compare(o1, o2, firstNonCarryRaceColumnInMedalSeries::getFleetOfCompetitor,
                        firstNonCarryRaceColumnInMedalSeries::getAllCompetitors,
                        (first, second) -> compareByInMedalSeriesFleetRules(first, second, totalPointsSupplier,
                                medalSeriesInWhichBothScored, openingSeriesTotalRankComparator, nullScoresAreBetter,
                                leaderboard, timePoint, cache),
                        (first, second) -> openingSeriesTotalRankComparator.get().compare(first, second),
                        (unassigned, assigned) -> logger.warning("Competitor " + unassigned.getName()
                                + " has a score in medal series " + medalSeriesInWhichBothScored.getName()
                                + " but is not assigned to a fleet; ranking worse than " + assigned.getName()));
            }
        }
        return result;
    }

    /**
     * Compares two competitors who scored in the same fleet of the same medal series by the following criteria,
     * in this order of decreasing precedence:
     * <ul>
     * <li>The number of "wins" (including the wins carried from an earlier stage and noted in the corresponding "carry forward" column)</li>
     * <li>The scores achieved in the medal races, from last to first, until the first difference is found</li>
     * <li>The opening series rank</li>
     * </ul>
     */
    private int compareByInMedalSeriesFleetRules(Competitor o1, Competitor o2,
            BiFunction<Competitor, RaceColumn, Double> totalPointsSupplier, final Series medalSeriesInWhichBothScored,
            final Supplier<LeaderboardTotalRankComparator> openingSeriesTotalRankComparator,
            boolean nullScoresAreBetter, Leaderboard leaderboard, TimePoint timePoint,
            WindLegTypeAndLegBearingAndORCPerformanceCurveCache cache) {
        return WinBasedStageRanking.compare(o1, o2, medalSeriesInWhichBothScored.getRaceColumns(),
                medalSeriesInWhichBothScored.getRaceColumns(), this, leaderboard, totalPointsSupplier, totalPointsSupplier,
                (first, second) -> {
                    assert Util.stream(medalSeriesInWhichBothScored.getRaceColumns())
                            .allMatch(column -> column.getFleetOfCompetitor(o1) == column.getFleetOfCompetitor(o2));
                    return getScoreComparator(nullScoresAreBetter).compare(first, second);
                }, (first, second) -> openingSeriesTotalRankComparator.get().compare(first, second), timePoint, cache);
    }

    /**
     * Still returns {@code null} if {@link Leaderboard#getNetPoints(Competitor, RaceColumn, TimePoint, Set)} returns {@code null}.
     * Otherwise, if the {@code raceColumn} is a medal race column and not the medal series' carry-forward column, 1.0 is returned
     * for a win, 0.0 for non-wins. The carry-column's contents in a medal series are returned as defined by the leaderboard.
     */
    @Override
    public Double getNetPointsForScoreSum(AbstractSimpleLeaderboardImpl leaderboard, Competitor competitor,
            RaceColumn raceColumn, TimePoint timePoint, Set<RaceColumn> discardedRaceColumns) {
        final Double result;
        final Double netPoints = super.getNetPointsForScoreSum(leaderboard, competitor, raceColumn, timePoint, discardedRaceColumns);
        if (netPoints != null && isWinBasedColumn(leaderboard, raceColumn) && !raceColumn.isCarryForward()) {
            // TODO bug 5778: consider passing through a cache object
            final LeaderboardDTOCalculationReuseCache cache = new LeaderboardDTOCalculationReuseCache(timePoint);
            result = isWin(leaderboard, competitor, raceColumn, timePoint, c->leaderboard.getTotalPoints(c, raceColumn, timePoint, cache),
                    cache) ? 1.0 : 0.0;
        } else {
            result = netPoints; // includes the null case
        }
        return result;
    }

    /** Selects columns whose displayed contribution is a win, independently of their effective race points. */
    protected boolean isWinBasedColumn(final Leaderboard leaderboard, final RaceColumn raceColumn) {
        return raceColumn.isMedalRace();
    }

    /**
     * In equal-weighted semifinal fleets A/B a different number of races may be sailed until any one competitor
     * in that fleet has reached the required number of wins. Therefore, the number of races
     * scored is not a criterion for this scoring scheme.
     */
    @Override
    public int compareByNumberOfRacesScored(int competitor1NumberOfRacesScored, int competitor2NumberOfRacesScored) {
        return 0;
    }

    @Override
    public double getScoreFactor(RaceColumn raceColumn) {
        Double factor = raceColumn.getExplicitFactor();
        if (factor == null) {
            factor = 1.0;
        }
        return factor;
    }

    /**
     * A carry-forward column in a medal series for this scoring scheme means that the points in the column represent a
     * number of wins carried forward into this series. Other than that, the regular logic applies: one point for a
     * {@link #isWin(Leaderboard, Competitor, RaceColumn, TimePoint, Function, WindLegTypeAndLegBearingAndORCPerformanceCurveCache)
     * win}, zero for non-win, adding to {@code numberOfMedalRacesWonSoFar} or starting with zero if
     * {@link RaceColumn#isStartsWithZeroScore()}.
     */
    @Override
    public int getWinCount(Leaderboard leaderboard, Competitor competitor, RaceColumn raceColumn,
            final Double totalPoints, TimePoint timePoint, Function<Competitor, Double> totalPointsSupplier,
            WindLegTypeAndLegBearingAndORCPerformanceCurveCache cache) {
        final Integer winCount;
        if (raceColumn.isCarryForward()) {
            winCount = totalPoints == null ? 0 : totalPoints.intValue();
        } else {
            winCount = super.getWinCount(leaderboard, competitor, raceColumn, totalPoints, timePoint, totalPointsSupplier, cache);
        }
        return winCount;
    }

    /**
     * After some back and forth between the Formula Kite class and World Sailing and the IOC, it seems they now settle for
     * an approach by which the "winner" of a race is called the competitor with the lowest score. With the other special rule
     * of making a standard penalty {@link MaxPointsReason#STP STP} count 1.1 (instead of 1.0) during the medal series, ties
     * between winner and runner-up are to be avoided.<p>
     *
     * (Used to be, based on OG2024_SAL_ORIS_R8_V1.2_20230330.pdf: "A boat shall be credited with a win when it is scored with one point
     * in a medal series race.")
     */
    @Override
    public boolean isWin(Leaderboard leaderboard, Competitor competitor, RaceColumn raceColumn, TimePoint timePoint,
            Function<Competitor, Double> totalPointsSupplier,
            WindLegTypeAndLegBearingAndORCPerformanceCurveCache cache) {
        final Fleet fleetOfCompetitor = raceColumn.getFleetOfCompetitor(competitor);
        final Double competitorTotalPoints = totalPointsSupplier.apply(competitor);
        final Comparator<Double> scoreComparator = getScoreComparator(/* nullScoresAreBetter */ false);
        for (final Competitor otherCompetitor : leaderboard.getCompetitors()) {
            if (otherCompetitor != competitor && raceColumn.getFleetOfCompetitor(otherCompetitor) == fleetOfCompetitor) {
                final int totalPointsCompareResult = scoreComparator.compare(competitorTotalPoints, totalPointsSupplier.apply(otherCompetitor));
                if (totalPointsCompareResult > 0) {
                    // otherCompetitor is in same fleet and has a better score ("less" in the view of the score comparator)
                    // so competitor hasn't won this race
                    return false;
                } else if (totalPointsCompareResult == 0) {
                    // both have the same score; compare by finishing order:
                    final int finishingOrderCompareResult = Integer.compare(leaderboard.getTrackedRank(competitor, raceColumn, timePoint, cache),
                            leaderboard.getTrackedRank(otherCompetitor, raceColumn, timePoint, cache));
                    if (finishingOrderCompareResult > 0) {
                        // competitor is ranked worse than otherCompetitor at timePoint, so hasn't won
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /**
     * When the competitors have valid medal race scores, this scoring scheme ignores the score sums altogether and
     * assumes that
     * {@link #compareByLastMedalRacesCriteria(Competitor, Iterable, Competitor, Iterable, boolean, Leaderboard, Iterable, BiFunction, WindLegTypeAndLegBearingAndORCPerformanceCurveCache, TimePoint, int, int, int)}
     * handles the medal series ranking altogether.
     */
    @Override
    public int compareByScoreSum(final Competitor o1, final Iterable<Pair<RaceColumn, Double>> o1Scores, final double o1ScoreSum,
            final Competitor o2, final Iterable<Pair<RaceColumn, Double>> o2Scores, final double o2ScoreSum, final boolean nullScoresAreBetter,
            final boolean haveValidMedalRaceScores, final Supplier<Map<Competitor, Integer>> competitorsRankedByOpeningSeries) {
        return haveValidMedalRaceScores ? 0 : super.compareByScoreSum(o1, o1Scores, o1ScoreSum, o2, o2Scores, o2ScoreSum, nullScoresAreBetter, haveValidMedalRaceScores, competitorsRankedByOpeningSeries);
    }

    /**
     * The sum of medal race scores is not of interest to ranking when using this scoring scheme. See
     * {@link #compareByMedalRacesWon(int, int)} instead.
     */
    @Override
    public int compareByMedalRaceScore(final Competitor o1, final Competitor o2, final Double o1MedalRaceScore, final Double o2MedalRaceScore,
            final Iterable<Pair<RaceColumn, Double>> o1ScoringMedalRaces, final Iterable<Pair<RaceColumn, Double>> o2ScoringMedalRaces,
            final TimePoint timePoint, final Leaderboard leaderboard, final Map<Competitor, Set<RaceColumn>> discardedRaceColumnsPerCompetitor,
            final BiFunction<Competitor, RaceColumn, Double> totalPointSupplier, final boolean nullScoresAreBetter,
            final WindLegTypeAndLegBearingAndORCPerformanceCurveCache cache) {
        return 0;
    }

    /**
     * The default implementation will do an RRS A8.1 comparison (sort results, compare one by one "from the top" and
     * decide upon the first difference), across <em>all</em> scores throughout the leaderboard. Here, however, we need
     * to distinguish between competitors who only sailed in the opening series (anything preceding the first medal
     * series), and those who did score in at least one medal race, because the medal series are evaluated only by wins
     * and as a secondary tie breaker then by the medal race scores looked at from the end, and after that the rank at
     * the end of the opening series.
     * <p>
     *
     * It is safe to assume that if {@code o1} has valid medal series scores then so will {@code o2}, and vice versa,
     * because otherwise ranking by medal series participation would already have decided who ranks better. If none has
     * score in a medal race then we default to the {@code super} implementation with a default RRS A8.1 decision.
     * <p>
     *
     * Otherwise (both have scored in at least one medal race) we have to assume that both sailed in the same medal
     * series, scored the same number of wins (including wins carried forward) and were also tied on the scores in their
     * respective last medal race. Then, the decision is to be made based on the opening series rank, which in itself
     * includes the entire tie-breaking rule set with
     * {@link #compareByBetterScore(Competitor, Iterable, Competitor, Iterable, Iterable, boolean, TimePoint, Leaderboard, Map, BiFunction, WindLegTypeAndLegBearingAndORCPerformanceCurveCache)}
     * etc., only up to the end of the opening series.
     */
    @Override
    public int compareByBetterScore(final Competitor o1, final Iterable<Pair<RaceColumn, Double>> o1Scores, final Competitor o2,
            final Iterable<Pair<RaceColumn, Double>> o2Scores, final Iterable<RaceColumn> raceColumnsToConsider,
            final boolean nullScoresAreBetter, final TimePoint timePoint, final Leaderboard leaderboard,
            final Map<Competitor, Set<RaceColumn>> discardedRaceColumnsPerCompetitor,
            final BiFunction<Competitor, RaceColumn, Double> totalPointsSupplier,
            final WindLegTypeAndLegBearingAndORCPerformanceCurveCache cache) {
        final int result;
        if (!hasMedalScores(o1Scores)) {
            result = compareByA81TieBreak(o1, o1Scores, o2, o2Scores, raceColumnsToConsider, nullScoresAreBetter, timePoint,
                    leaderboard, discardedRaceColumnsPerCompetitor, totalPointsSupplier, cache);
        } else {
            final LeaderboardTotalRankComparator openingSeriesRankComparator = getOpeningSeriesRankComparator(
                    raceColumnsToConsider, nullScoresAreBetter, timePoint, leaderboard, totalPointsSupplier, cache);
            result = openingSeriesRankComparator.compare(o1, o2);
        }
        return result;
    }

    /**
     * Computes a tie break; this default implementation delegates to the super-class implementation which is
     * expected to compute a regular A8.1 tie break, sorting the scores so the best are first, and then looking
     * for the first difference.<p>
     *
     * Subclasses may change this behavior, e.g., so that 0 is returned and hence A8.1 is ignored; this will
     * usually then default to a comparison based on A8.2 (last race).
     */
    protected int compareByA81TieBreak(final Competitor o1, final Iterable<Pair<RaceColumn, Double>> o1Scores, final Competitor o2,
            final Iterable<Pair<RaceColumn, Double>> o2Scores, final Iterable<RaceColumn> raceColumnsToConsider, final boolean nullScoresAreBetter,
            final TimePoint timePoint, final Leaderboard leaderboard,
            final Map<Competitor, Set<RaceColumn>> discardedRaceColumnsPerCompetitor,
            final BiFunction<Competitor, RaceColumn, Double> totalPointsSupplier, final WindLegTypeAndLegBearingAndORCPerformanceCurveCache cache) {
        return super.compareByBetterScore(o1, o1Scores, o2, o2Scores, raceColumnsToConsider, nullScoresAreBetter, timePoint,
                leaderboard, discardedRaceColumnsPerCompetitor, totalPointsSupplier, cache);
    }

    private boolean hasMedalScores(final Iterable<Pair<RaceColumn, Double>> o1Scores) {
        return Util.stream(o1Scores).anyMatch(p->p.getA().isMedalRace() && p.getB() != null);
    }

    @Override
    public Double getPenaltyScore(RaceColumn raceColumn, Competitor competitor, MaxPointsReason maxPointsReason,
            Integer numberOfCompetitorsInRace,
            NumberOfCompetitorsInLeaderboardFetcher numberOfCompetitorsInLeaderboardFetcher, TimePoint timePoint,
            Leaderboard leaderboard, Supplier<Double> uncorrectedScoreProvider) {
        final Double result;
        if ((maxPointsReason == MaxPointsReason.STP || maxPointsReason == MaxPointsReason.SCP) && isWinBasedColumn(leaderboard, raceColumn)) {
            final Double uncorrectedScore = uncorrectedScoreProvider.get();
            result = uncorrectedScore == null ? null : uncorrectedScore + 1.1;
        } else {
            result = super.getPenaltyScore(raceColumn, competitor, maxPointsReason, numberOfCompetitorsInRace,
                    numberOfCompetitorsInLeaderboardFetcher, timePoint, leaderboard, uncorrectedScoreProvider);
        }
        return result;
    }
}
