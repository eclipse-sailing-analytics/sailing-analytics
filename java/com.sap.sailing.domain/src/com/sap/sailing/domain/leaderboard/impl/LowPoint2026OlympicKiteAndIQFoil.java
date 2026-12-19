package com.sap.sailing.domain.leaderboard.impl;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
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
import com.sap.sailing.domain.leaderboard.RankingPolicy;
import com.sap.sailing.domain.leaderboard.RankingPolicyContext;
import com.sap.sailing.domain.leaderboard.RankingRuleContext;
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
    public Optional<RankingPolicy> getRankingPolicy(final RankingPolicyContext context) {
        return getClass() == LowPoint2026OlympicKiteAndIQFoil.class ? Optional.of(createPolicy(context)) : Optional.empty();
    }

    private RankingPolicy createPolicy(final RankingPolicyContext context) {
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
        final EliminationStageRankingRule stagesRule = new EliminationStageRankingRule(stages,
                Arrays.asList(LowPoint2026OlympicKiteAndIQFoil::compareRaceStage,
                        LowPoint2026OlympicKiteAndIQFoil::compareRaceStage,
                        LowPoint2026OlympicKiteAndIQFoil::compareWinStage),
                new DirectQualificationPromotions(new int[] { 5, 3, 2 }), Arrays.asList(
                        new StagePromotionConnection(/* sourceStage */ 0, /* destinationStage */ 1, /* firstRank */ 1, /* lastRank */ 2),
                        new StagePromotionConnection(/* sourceStage */ 1, /* destinationStage */ 2, /* firstRank */ 1, /* lastRank */ 2)),
                opening, column -> isCarryColumn(context.getLeaderboard(), column));
        return new RankingPolicy(Arrays.asList(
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

    private static int compareRaceStage(final RankingRuleContext context, final List<RaceColumn> columns,
            final Competitor first, final Competitor second, final IndependentRankingResult qualification) {
        int result = ReverseRaceColumnComparison.compare(columns, first, second, context::getTotalPoints,
                context.getScoringScheme().getScoreComparator(context.isNullScoresAreBetter()));
        if (result == 0) {
            result = qualification.compare(first, second);
        }
        return result;
    }

    private static int compareWinStage(final RankingRuleContext context, final List<RaceColumn> columns,
            final Competitor first, final Competitor second, final IndependentRankingResult qualification) {
        final List<RaceColumn> selected = finalScope(columns, context.getCapturedLeaderboard(), context.getScoringScheme(),
                context::getTotalPoints, context.getTimePoint(), context.getTrackingCache());
        final List<RaceColumn> races = Util.asList(Util.filter(selected,
                column -> !isCarryColumn(context.getCapturedLeaderboard(), column)));
        return WinBasedStageRanking.compare(first, second, selected, races, context.getScoringScheme(),
                context.getCapturedLeaderboard(), context::getTotalPoints,
                (competitor, column) -> effectiveRaceRank(context, competitor, column),
                Comparator.nullsLast(Integer::compare), qualification, context.getTimePoint(), context.getTrackingCache());
    }

    private static List<RaceColumn> finalScope(final Iterable<? extends RaceColumn> columns, final Leaderboard leaderboard,
            final ScoringScheme scheme, final BiFunction<Competitor, RaceColumn, Double> points, final TimePoint timePoint,
            final WindLegTypeAndLegBearingAndORCPerformanceCurveCache cache) {
        return FirstToWinRaceScope.select(columns, column -> isCarryColumn(leaderboard, column), /* target */ 2,
                scheme, leaderboard, points, timePoint, cache);
    }

    /** Effective rank preserves equal corrected scores instead of resolving them by display or tracking order. */
    private static Integer effectiveRaceRank(final RankingRuleContext context, final Competitor competitor,
            final RaceColumn column) {
        final Double score = context.getTotalPoints(competitor, column);
        Integer result = null;
        if (score != null) {
            result = 1;
            final Comparator<Double> comparator = context.getScoringScheme().getScoreComparator(/* nullScoresAreBetter */ false);
            for (final Competitor other : context.getCapturedLeaderboard().getCompetitors()) {
                if (column.getFleetOfCompetitor(other) == column.getFleetOfCompetitor(competitor)
                        && comparator.compare(context.getTotalPoints(other, column), score) < 0) {
                    result++;
                }
            }
        }
        return result;
    }

    @Override
    protected boolean isWinBasedColumn(final Leaderboard leaderboard, final RaceColumn column) {
        return column.isMedalRace() && stageIndex(column, leaderboard) == 2;
    }

    /** Flexible columns have no Series carry flag, so the preset binds the third Medal column explicitly. */
    private static boolean isCarryColumn(final Leaderboard leaderboard, final RaceColumn column) {
        boolean result = column.isCarryForward();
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

    @Override
    public Double getNetPointsForDisplay(final Leaderboard leaderboard, final Competitor competitor,
            final RaceColumn column, final Double netPoints, final TimePoint timePoint,
            final WindLegTypeAndLegBearingAndORCPerformanceCurveCache cache) {
        return netPoints != null && isWinBasedColumn(leaderboard, column) && !isCarryColumn(leaderboard, column)
                ? isWin(leaderboard, competitor, column, timePoint,
                        sailor -> leaderboard.getTotalPoints(sailor, column, timePoint, cache), cache) ? 1.0 : 0.0
                : netPoints;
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
        int latestFlexibleStage = -1;
        for (final RaceColumn column : columns) {
            if (!(column instanceof RaceColumnInSeries) && column.isMedalRace()
                    && leaderboard.getTotalPoints(competitor, column, timePoint) != null) {
                latestFlexibleStage = stageIndex(column, leaderboard);
            }
        }
        final double result;
        if (latestFlexibleStage < 0) {
            result = super.getNetPoints(leaderboard, competitor, columns, timePoint);
        } else {
            double sum = 0;
            for (final RaceColumn column : columns) {
                if (column.isMedalRace() && stageIndex(column, leaderboard) == latestFlexibleStage) {
                    final Double points = getNetPointsForScoreSum(leaderboard, competitor, column, timePoint,
                            java.util.Collections.emptySet());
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
        int result;
        if (column instanceof RaceColumnInSeries) {
            result = seriesStageIndex((RaceColumnInSeries) column);
        } else {
            result = 0;
            for (final RaceColumn candidate : leaderboard.getRaceColumns()) {
                if (candidate == column) {
                    break;
                }
                if (candidate.isMedalRace() && !candidate.isCarryForward() && result < 2) {
                    result++;
                }
            }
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
