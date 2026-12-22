package com.sap.sailing.domain.leaderboard.impl;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.Fleet;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.base.RaceColumnInSeries;
import com.sap.sailing.domain.base.Series;
import com.sap.sailing.domain.common.ScoringSchemeType;
import com.sap.sailing.domain.leaderboard.Leaderboard;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingPolicy;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingPolicyContext;
import com.sap.sailing.domain.leaderboard.ResultDiscardingRule;
import com.sap.sailing.domain.leaderboard.ThresholdBasedResultDiscardingRule;
import com.sap.sailing.domain.tracking.WindLegTypeAndLegBearingAndORCPerformanceCurveCache;
import com.sap.sse.common.TimePoint;
import com.sap.sse.common.Util;

/**
 * Sailing Champions League 2022 Notice of Race 11.4 and 11.5: first to two wins, with remaining places
 * calculated from Final points under Appendix A. This is a distinct preset from
 * {@link LowPointFirstToWinTwoRaces}, whose unconditional carry and last-Medal priorities serve a different
 * format. Non-finalists retain ordinary Opening-series scoring, including its configured discard pools.
 * <p>
 * Configure one Medal Series, starting with the manually entered Opening place (usually named Q), followed
 * by its sailed Final races. That first column is bound by position, never by its translated name or carry
 * flag; the flag is optional for compatibility with the 2022 Vilamoura configuration. Q1 grants one bonus
 * win, Q2/Q3/Q4 grant none. All four values remain points in the Final total and ordinary A8 comparisons.
 * The Series must reset scores and exclude no results. A flexible leaderboard uses the same first-Medal
 * binding and this preset supplies its Final-only total because flexible columns cannot store a reset.
 * <p>
 * A two-win winner ranks first even with a worse points total. Other Final places use Q plus sailed Final
 * scores, then A8.1, then A8.2 over that same scope. Only while nobody has reached two wins (including live
 * results or termination without a winner) does Q break tied totals before A8. This decision is event-wide,
 * not restricted to the compared pair. See {@link FirstToWinPointsStageRankingRule} for the reusable rule.
 */
public class LowPointSailingChampionsLeague2022 extends LowPoint {
    private static final long serialVersionUID = 7297243132586396619L;

    @Override
    public ScoringSchemeType getType() {
        return ScoringSchemeType.LOW_POINT_SAILING_CHAMPIONS_LEAGUE_2022;
    }

    @Override
    public Optional<LeaderboardRankingPolicy> getLeaderboardRankingPolicy(final LeaderboardRankingPolicyContext context) {
        final Optional<LeaderboardRankingPolicy> result;
        if (getClass() == LowPointSailingChampionsLeague2022.class) {
            final List<RaceColumn> opening = new ArrayList<>();
            final List<RaceColumn> finals = new ArrayList<>();
            for (final RaceColumn column : context.getRaceColumns()) {
                if (column.isMedalRace()) {
                    validateFinalColumn(context.getLeaderboard(), column);
                    finals.add(column);
                } else {
                    opening.add(column);
                }
            }
            result = Optional.of(new LeaderboardRankingPolicy(Arrays.asList(DefaultLeaderboardRankingRules.AUTHORITATIVE_FLEETS,
                    DefaultLeaderboardRankingRules.PROVISIONAL_FLEETS,
                    new FirstToWinPointsStageRankingRule(finals, openingPlaceColumn(context.getLeaderboard()), /* target */ 2, opening),
                    DefaultLeaderboardRankingRules.STABLE_DISPLAY_ORDER)));
        } else {
            result = Optional.empty();
        }
        return result;
    }

    /** Invalid settings are rejected rather than silently changing the event's authoritative discard rules. */
    private void validateFinalColumn(final Leaderboard leaderboard, final RaceColumn column) {
        final ResultDiscardingRule discards;
        if (column instanceof RaceColumnInSeries) {
            final Series series = ((RaceColumnInSeries) column).getSeries();
            if (!series.isStartsWithZeroScore()
                    || series != ((RaceColumnInSeries) openingPlaceColumn(leaderboard)).getSeries()) {
                throw new IllegalArgumentException("SCL 2022 requires one resetting Final Series");
            }
            if (series.getResultDiscardingRule() != null) {
                discards = series.getResultDiscardingRule();
            } else {
                discards = leaderboard.getResultDiscardingRule();
            }
        } else {
            discards = leaderboard.getResultDiscardingRule();
        }
        // A null Series rule in a per-Series configuration contributes no discards.
        final boolean noDiscards = discards instanceof PerSeriesResultDiscardingRuleImpl
                || discards instanceof ThresholdBasedResultDiscardingRule
                        && ((ThresholdBasedResultDiscardingRule) discards).getDiscardIndexResultsStartingWithHowManyRaces().length == 0;
        if (getScoreFactor(column) != 1.0 || !noDiscards) {
            throw new IllegalArgumentException("SCL 2022 Final requires factor 1 and no discards");
        }
    }

    private RaceColumn openingPlaceColumn(final Leaderboard leaderboard) {
        return Util.first(Util.filter(leaderboard.getRaceColumns(), RaceColumn::isMedalRace));
    }

    @Override
    public double getScoreFactor(final RaceColumn column) {
        final Double explicit = column.getExplicitFactor();
        return explicit == null ? 1.0 : explicit;
    }

    @Override
    public int getWinCount(final Leaderboard leaderboard, final Competitor competitor, final RaceColumn column,
            final Double totalPoints, final TimePoint timePoint, final Function<Competitor, Double> totalPointsSupplier,
            final WindLegTypeAndLegBearingAndORCPerformanceCurveCache cache) {
        return column == openingPlaceColumn(leaderboard) ? totalPoints != null && totalPoints == 1.0 ? 1 : 0
                : super.getWinCount(leaderboard, competitor, column, totalPoints, timePoint, totalPointsSupplier, cache);
    }

    @Override
    public Optional<Map<Competitor, Integer>> prepareWinCounts(final Leaderboard leaderboard,
            final RaceColumn column, final TimePoint timePoint, final Function<Competitor, Double> points,
            final WindLegTypeAndLegBearingAndORCPerformanceCurveCache cache) {
        final Optional<Map<Competitor, Integer>> result;
        if (getClass() == LowPointSailingChampionsLeague2022.class) {
            final Map<Competitor, Integer> counts = new HashMap<>();
            final boolean carry = column == openingPlaceColumn(leaderboard);
            for (final Competitor competitor : leaderboard.getCompetitors()) {
                final Double score = points.apply(competitor);
                counts.put(competitor, carry && score != null && score == 1.0 ? 1 : 0);
            }
            if (!carry) {
                // The ordinary isWin callback uses this same order, but formerly sorted it once per sailor.
                final Set<Fleet> seen = Collections.newSetFromMap(new IdentityHashMap<>());
                final Set<Competitor> winners = new HashSet<>();
                for (final Competitor competitor : leaderboard.getCompetitorsFromBestToWorst(column, timePoint, points, cache)) {
                    if (seen.add(column.getFleetOfCompetitor(competitor)) && points.apply(competitor) != null) {
                        winners.add(competitor);
                    }
                }
                for (final Competitor competitor : winners) {
                    if (counts.containsKey(competitor)) {
                        counts.put(competitor, /* value */ 1);
                    }
                }
            }
            result = Optional.of(counts);
        } else {
            result = Optional.empty();
        }
        return result;
    }

    /** Final participants display the same Q-inclusive points total used for ranking, never a win-count total. */
    @Override
    public double getNetPoints(final AbstractSimpleLeaderboardImpl leaderboard, final Competitor competitor,
            final Iterable<RaceColumn> raceColumnsToConsider, final TimePoint timePoint) {
        final List<RaceColumn> columns = Util.asList(raceColumnsToConsider);
        final Set<RaceColumn> discards = leaderboard.getResultDiscardingRule().getDiscardedRaceColumns(competitor,
                leaderboard, columns, timePoint, this);
        boolean hasFinalScore = false;
        double finalPoints = 0;
        for (final RaceColumn column : columns) {
            if (column.isMedalRace() && isValidInNetScore(leaderboard, column, competitor, timePoint)) {
                final Double net = getNetPointsForScoreSum(leaderboard, competitor, column, timePoint, discards);
                if (net != null) {
                    hasFinalScore = true;
                    finalPoints += net;
                }
            }
        }
        final double result;
        if (hasFinalScore) {
            result = finalPoints;
        } else {
            result = super.getNetPoints(leaderboard, competitor, columns, timePoint);
        }
        return result;
    }
}
