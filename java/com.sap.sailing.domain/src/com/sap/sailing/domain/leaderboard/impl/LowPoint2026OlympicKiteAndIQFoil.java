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

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.Fleet;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.base.RaceColumnInSeries;
import com.sap.sailing.domain.base.Series;
import com.sap.sailing.domain.common.MaxPointsReason;
import com.sap.sailing.domain.common.ScoringSchemeType;
import com.sap.sailing.domain.leaderboard.Leaderboard;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingPolicy;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingPolicyContext;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingRuleContext;
import com.sap.sailing.domain.leaderboard.RankingResultDefinition;
import com.sap.sailing.domain.leaderboard.ScoringScheme;
import com.sap.sailing.domain.tracking.WindLegTypeAndLegBearingAndORCPerformanceCurveCache;
import com.sap.sse.common.TimePoint;
import com.sap.sse.common.Util;

/**
 * Formula Kite/iQFOiL 2026 format: ordinary Qualification, one Quarterfinal, one Semifinal, then a
 * first-to-two-wins Final. Qualification ranks 6–10 enter Quarterfinal, 3–5 enter Semifinal and 1–2
 * enter Final. The two best sailors in each elimination race advance. Assignments are event inputs;
 * the scorer protects direct entrants but does not create races or assign competitors.
 * <p>
 * A regatta binds its first, second and third Medal Series to those stages, independently of their names.
 * A flexible leaderboard binds its first two non-carry Medal columns to the single-race stages and the
 * third Medal column to manual Final carry and subsequent Medal columns to Final races. Qualification
 * comprises all selected non-Medal columns and retains
 * the leaderboard's authoritative discard pools. Configure each elimination Series with an explicit
 * empty discard rule and score reset. The Final carry column contains manually entered wins (normally
 * 1,1,0,0); this scheme neither calculates nor overwrites them.
 * <p>
 * Final wins use the unique lowest effective score in the racing fleet. Reverse Final ties use ranks
 * induced by those same effective scores; equal penalty scores retain equal rank, regardless of raw
 * tracked finish order. An unresolved winning score tie awards no invented win. Live results are used
 * before the target is reached. Removing all Final race results restores Semifinal classification while
 * protecting the two direct finalists, even when carry entries or assignments remain.
 */
public class LowPoint2026OlympicKiteAndIQFoil extends LowPointFirstToWinThreeRaces {
    private static final long serialVersionUID = -8988754708820994944L;

    @Override
    public ScoringSchemeType getType() {
        return ScoringSchemeType.LOW_POINT_2026_OLYMPIC_KITE_AND_IQFOIL;
    }

    @Override
    public Optional<LeaderboardRankingPolicy> getLeaderboardRankingPolicy(final LeaderboardRankingPolicyContext context) {
        return getClass() == LowPoint2026OlympicKiteAndIQFoil.class ? Optional.of(createLeaderboardRankingPolicy(context)) : Optional.empty();
    }

    private LeaderboardRankingPolicy createLeaderboardRankingPolicy(final LeaderboardRankingPolicyContext context) {
        final List<RaceColumn> opening = new ArrayList<>();
        final List<List<RaceColumn>> stages = Arrays.asList(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        for (final RaceColumn column : context.getRaceColumns()) {
            if (!column.isMedalRace()) {
                opening.add(column);
            } else {
                final int index = stageIndex(column, context.getLeaderboard());
                if (index < 0 || index >= stages.size()) {
                    throw new IllegalArgumentException("The 2026 format requires Quarterfinal, Semifinal and Final stages");
                }
                validateMedalColumn(column, index);
                stages.get(index).add(column);
            }
        }
        final RankingResultDefinition<FinalEvidence> finalEvidence = new RankingResultDefinition<>(
                calculation -> new FinalEvidence(calculation, stages.get(/* index */ 2)));
        final EliminationStageRankingRule stagesRule = new EliminationStageRankingRule(stages,
                Arrays.asList(LowPoint2026OlympicKiteAndIQFoil::compareRaceStage,
                        LowPoint2026OlympicKiteAndIQFoil::compareRaceStage,
                         (calculation, columns, first, second, qualification) -> calculation.getResult(finalEvidence)
                                 .compare(first, second, qualification)),
                new DirectQualificationPromotions(new int[] { 5, 3, 2 }), Arrays.asList(
                        new StagePromotionConnection(/* sourceStage */ 0, /* destinationStage */ 1, /* firstRank */ 1, /* lastRank */ 2),
                        new StagePromotionConnection(/* sourceStage */ 1, /* destinationStage */ 2, /* firstRank */ 1, /* lastRank */ 2)),
                opening, column -> isCarryColumn(context.getLeaderboard(), column));
        return new LeaderboardRankingPolicy(Arrays.asList(
                DefaultLeaderboardRankingRules.AUTHORITATIVE_FLEETS, stagesRule,
                DefaultLeaderboardRankingRules.STABLE_DISPLAY_ORDER));
    }

    /** Rejects contradictory stage configuration instead of silently changing authoritative model settings. */
    private void validateMedalColumn(final RaceColumn column, final int stage) {
        if (getScoreFactor(column) != 1.0) {
            throw new IllegalArgumentException("The 2026 elimination races and win carries require scoring factor 1");
        }
        if (column instanceof RaceColumnInSeries) {
            final Series series = ((RaceColumnInSeries) column).getSeries();
            if (!series.isStartsWithZeroScore() || series.getResultDiscardingRule() == null
                    || series.getResultDiscardingRule().getDiscardIndexResultsStartingWithHowManyRaces().length != 0) {
                throw new IllegalArgumentException("The 2026 elimination Series require score resets and explicit empty discard rules");
            }
            if (series.isFirstColumnNonDiscardableCarryForward() != (stage == 2)) {
                throw new IllegalArgumentException("Only the 2026 Final requires a first non-discardable earned-win carry column");
            }
            if (stage < 2 && Util.size(series.getRaceColumns()) != 1) {
                throw new IllegalArgumentException("The 2026 Quarterfinal and Semifinal each require one race column");
            }
        }
    }

    private static int compareRaceStage(final LeaderboardRankingRuleContext context, final List<RaceColumn> columns,
            final Competitor first, final Competitor second, final Comparator<Competitor> qualification) {
        final int raceComparison = ReverseRaceColumnComparison.compare(columns, first, second, context::getTotalPoints,
                context.getScoringScheme().getScoreComparator(context.isNullScoresAreBetter()));
        final int result;
        if (raceComparison == 0) {
            result = qualification.compare(first, second);
        } else {
            result = raceComparison;
        }
        return result;
    }

    /** Completed Final evidence: the valid prefix, fleet-local effective ranks and win totals are built once. */
    private static class FinalEvidence {
        private final List<RaceColumn> races;
        private final Map<RaceColumn, FleetRaceRanking> ranks = new HashMap<>();
        private final Map<Competitor, Integer> wins = new HashMap<>();

        private FinalEvidence(final LeaderboardRankingRuleContext context, final List<RaceColumn> columns) {
            final Leaderboard leaderboard = context.getCapturedLeaderboard();
            final List<RaceColumn> selected = FirstToWinRaceScope.select(columns,
                    column -> isCarryColumn(leaderboard, column), /* target */ 2, leaderboard.getCompetitors(),
                    context::getTotalPoints, context::getWinCount);
            races = Util.asList(Util.filter(selected, column -> !isCarryColumn(leaderboard, column)));
            for (final RaceColumn column : races) {
                ranks.put(column, new FleetRaceRanking(leaderboard.getCompetitors(), column,
                        competitor -> context.getTotalPoints(competitor, column),
                        context.getScoringScheme().getScoreComparator(/* nullScoresAreBetter */ false),
                        (first, second) -> 0));
            }
            for (final Competitor competitor : leaderboard.getCompetitors()) {
                int count = 0;
                for (final RaceColumn column : selected) {
                    count += context.getWinCount(competitor, column);
                }
                wins.put(competitor, count);
            }
        }

        private int compare(final Competitor first, final Competitor second, final Comparator<Competitor> qualification) {
            return WinBasedStageRanking.compare(first, second, competitor -> wins.get(competitor), races,
                    (competitor, column) -> ranks.get(column).getBestRank(competitor),
                    Comparator.nullsLast(Integer::compare), qualification);
        }
    }

    private static List<RaceColumn> finalScope(final Iterable<? extends RaceColumn> columns, final Leaderboard leaderboard,
            final ScoringScheme scheme, final BiFunction<Competitor, RaceColumn, Double> points, final TimePoint timePoint,
            final WindLegTypeAndLegBearingAndORCPerformanceCurveCache cache) {
        final Map<RaceColumn, Optional<Map<Competitor, Integer>>> wins = new HashMap<>();
        return FirstToWinRaceScope.select(columns, column -> isCarryColumn(leaderboard, column), /* target */ 2,
                leaderboard.getCompetitors(), points, (competitor, column) -> {
                    final Optional<Map<Competitor, Integer>> prepared = wins.computeIfAbsent(column,
                            race -> scheme.prepareWinCounts(leaderboard, race, timePoint, sailor -> points.apply(sailor, race), cache));
                    return prepared.isPresent() ? prepared.get().get(competitor)
                            : scheme.getWinCount(leaderboard, competitor, column, points.apply(competitor, column),
                                    timePoint, sailor -> points.apply(sailor, column), cache);
                });
    }

    @Override
    public Optional<Map<Competitor, Integer>> prepareWinCounts(final Leaderboard leaderboard,
            final RaceColumn column, final TimePoint timePoint, final Function<Competitor, Double> points,
            final WindLegTypeAndLegBearingAndORCPerformanceCurveCache cache) {
        final Optional<Map<Competitor, Integer>> result;
        if (getClass() == LowPoint2026OlympicKiteAndIQFoil.class) {
            final Map<Competitor, Integer> counts = new HashMap<>();
            if (isCarryColumn(leaderboard, column)) {
                for (final Competitor competitor : leaderboard.getCompetitors()) {
                    final Double score = points.apply(competitor);
                    counts.put(competitor, score == null ? 0 : score.intValue());
                }
            } else {
                final FleetRaceRanking ranks = new FleetRaceRanking(leaderboard.getCompetitors(), column, points,
                        getScoreComparator(/* nullScoresAreBetter */ false), (first, second) -> 0);
                for (final Competitor competitor : leaderboard.getCompetitors()) {
                    final boolean soleLeader = Integer.valueOf(/* i */ 1).equals(ranks.getWorstRank(competitor));
                    final MaxPointsReason reason;
                    if (soleLeader) {
                        reason = leaderboard.getMaxPointsReason(competitor, column, timePoint);
                    } else {
                        reason = null;
                    }
                    counts.put(competitor, soleLeader && (reason == null || !reason.isAdvanceCompetitorsTrackedWorse()) ? 1 : 0);
                }
            }
            result = Optional.of(counts);
        } else {
            result = Optional.empty();
        }
        return result;
    }

    @Override
    protected boolean isWinBasedColumn(final Leaderboard leaderboard, final RaceColumn column) {
        return column.isMedalRace() && stageIndex(column, leaderboard) == 2;
    }

    /** Flexible columns have no Series carry flag, so the preset binds the third Medal column explicitly. */
    private static boolean isCarryColumn(final Leaderboard leaderboard, final RaceColumn column) {
        final boolean result;
        if (!(column instanceof RaceColumnInSeries) && column.isMedalRace()) {
            int medalIndex = 0;
            for (final RaceColumn candidate : leaderboard.getRaceColumns()) {
                if (candidate == column) {
                    break;
                }
                if (candidate.isMedalRace()) {
                    medalIndex++;
                }
            }
            result = medalIndex == 2;
        } else {
            result = column.isCarryForward();
        }
        return result;
    }

    @Override
    public int getWinCount(final Leaderboard leaderboard, final Competitor competitor, final RaceColumn column,
            final Double totalPoints, final TimePoint timePoint, final Function<Competitor, Double> totalPointsSupplier,
            final WindLegTypeAndLegBearingAndORCPerformanceCurveCache cache) {
        return isCarryColumn(leaderboard, column) ? totalPoints == null ? 0 : totalPoints.intValue()
                : super.getWinCount(leaderboard, competitor, column, totalPoints, timePoint, totalPointsSupplier, cache);
    }

    @Override
    public Double getNetPointsForScoreSum(final AbstractSimpleLeaderboardImpl leaderboard, final Competitor competitor,
            final RaceColumn column, final TimePoint timePoint, final Set<RaceColumn> discardedRaceColumns) {
        return isCarryColumn(leaderboard, column)
                ? leaderboard.getNetPoints(competitor, column, timePoint, discardedRaceColumns)
                : super.getNetPointsForScoreSum(leaderboard, competitor, column, timePoint, discardedRaceColumns);
    }

    /**
     * Flexible columns cannot store Series reset flags. Their preset-bound stage scopes therefore supply
     * the reset for the displayed total, while regatta leaderboards retain their authoritative Series settings.
     * Qualification keeps the normal configured discard calculation in both representations.
     */
    @Override
    public double getNetPoints(final AbstractSimpleLeaderboardImpl leaderboard, final Competitor competitor,
            final Iterable<RaceColumn> raceColumnsToConsider, final TimePoint timePoint) {
        final List<RaceColumn> suppliedColumns = Util.asList(raceColumnsToConsider);
        final List<RaceColumn> finalColumns = Util.asList(Util.filter(suppliedColumns,
                column -> isWinBasedColumn(leaderboard, column)));
        final List<RaceColumn> selectedFinal = finalScope(finalColumns, leaderboard, this,
                (sailor, column) -> leaderboard.getTotalPoints(sailor, column, timePoint), timePoint, /* cache */ null);
        final List<RaceColumn> columns = Util.asList(Util.filter(suppliedColumns,
                column -> !finalColumns.contains(column) || selectedFinal.contains(column)));
        return netPointsInSelectedColumns(leaderboard, competitor, columns, timePoint,
                (column, discards) -> getNetPointsForScoreSum(leaderboard, competitor, column, timePoint, discards));
    }

    @Override
    public Optional<Function<Competitor, Double>> prepareNetPoints(final AbstractSimpleLeaderboardImpl leaderboard,
            final Iterable<RaceColumn> raceColumnsToConsider, final TimePoint timePoint) {
        final Optional<Function<Competitor, Double>> result;
        if (getClass() == LowPoint2026OlympicKiteAndIQFoil.class) {
            final List<RaceColumn> supplied = Util.asList(raceColumnsToConsider);
            final List<RaceColumn> finals = Util.asList(Util.filter(supplied, column -> isWinBasedColumn(leaderboard, column)));
            final List<RaceColumn> selected = finalScope(finals, leaderboard, this,
                    (sailor, column) -> leaderboard.getTotalPoints(sailor, column, timePoint), timePoint, /* cache */ null);
            final List<RaceColumn> columns = Util.asList(Util.filter(supplied, column -> !finals.contains(column) || selected.contains(column)));
            final Map<RaceColumn, Map<Competitor, Integer>> wins = prepareDisplayWins(leaderboard, columns, timePoint);
            result = Optional.of(competitor -> netPointsInSelectedColumns(leaderboard, competitor, columns, timePoint,
                    (column, discards) -> isCarryColumn(leaderboard, column)
                            ? leaderboard.getNetPoints(competitor, column, timePoint, discards)
                            : getPreparedDisplayContribution(leaderboard, competitor, column, timePoint, discards, wins)));
        } else {
            result = Optional.empty();
        }
        return result;
    }

    private double netPointsInSelectedColumns(final AbstractSimpleLeaderboardImpl leaderboard, final Competitor competitor,
            final List<RaceColumn> columns, final TimePoint timePoint,
            final BiFunction<RaceColumn, Set<RaceColumn>, Double> contribution) {
        int latestFlexibleStage = -1;
        for (final RaceColumn column : columns) {
            if (!(column instanceof RaceColumnInSeries) && column.isMedalRace()
                    && leaderboard.getTotalPoints(competitor, column, timePoint) != null) {
                latestFlexibleStage = stageIndex(column, leaderboard);
            }
        }
        final double result;
        if (latestFlexibleStage < 0) {
            result = ScoringScheme.sumNetPoints(this, leaderboard, competitor, columns, timePoint, contribution);
        } else {
            double sum = 0;
            for (final RaceColumn column : columns) {
                if (column.isMedalRace() && stageIndex(column, leaderboard) == latestFlexibleStage) {
                    final Double points = contribution.apply(column, java.util.Collections.emptySet());
                    if (points != null) {
                        sum += points;
                    }
                }
            }
            result = sum;
        }
        return result;
    }

    @Override
    public boolean isWin(final Leaderboard leaderboard, final Competitor competitor, final RaceColumn column,
            final TimePoint timePoint, final Function<Competitor, Double> totalPointsSupplier,
            final WindLegTypeAndLegBearingAndORCPerformanceCurveCache cache) {
        final MaxPointsReason reason = leaderboard.getMaxPointsReason(competitor, column, timePoint);
        final Double score = totalPointsSupplier.apply(competitor);
        boolean result = score != null && (reason == null || !reason.isAdvanceCompetitorsTrackedWorse());
        if (result) {
            final Fleet fleet = column.getFleetOfCompetitor(competitor);
            final Comparator<Double> comparator = getScoreComparator(/* nullScoresAreBetter */ false);
            for (final Competitor other : leaderboard.getCompetitors()) {
                if (other != competitor && column.getFleetOfCompetitor(other) == fleet
                        && comparator.compare(score, totalPointsSupplier.apply(other)) >= 0) {
                    result = false;
                    break;
                }
            }
        }
        return result;
    }

    private static int stageIndex(final RaceColumn column, final Leaderboard leaderboard) {
        final int result;
        if (column instanceof RaceColumnInSeries) {
            result = seriesStageIndex((RaceColumnInSeries) column);
        } else {
            int stage = 0;
            for (final RaceColumn candidate : leaderboard.getRaceColumns()) {
                if (candidate == column) {
                    break;
                }
                if (candidate.isMedalRace() && !candidate.isCarryForward() && stage < 2) {
                    stage++;
                }
            }
            result = stage;
        }
        return result;
    }

    private static int seriesStageIndex(final RaceColumnInSeries column) {
        int result = 0;
        for (final Series series : column.getSeries().getRegatta().getSeries()) {
            if (series == column.getSeries()) {
                break;
            }
            if (series.isMedal()) {
                result++;
            }
        }
        return result;
    }
}
