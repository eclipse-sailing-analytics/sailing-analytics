package com.sap.sailing.domain.leaderboard.impl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.leaderboard.LeaderboardRankComparison;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingRule;
import com.sap.sailing.domain.leaderboard.RankingResultDefinition;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingRuleContext;
import com.sap.sse.common.Util.Pair;

/**
 * Ranks a points-based Final whose winner is selected by a win target. The supplied Final scope includes
 * an Opening-place carry and the sailed races, in leaderboard order. The carry remains an ordinary score
 * in the sum and in both Appendix A8 comparisons; its interpretation as a bonus win belongs to the scheme's
 * {@link com.sap.sailing.domain.leaderboard.ScoringScheme#getWinCount getWinCount} adapter.
 * <p>
 * Reaching the target takes precedence over points. Below that decision, equal Final point sums use the
 * supplied Opening-place column directly only while <em>no entrant</em> has reached the target. Thereafter
 * A8.1 and A8.2 decide, over precisely the supplied Final scope. Thus a winner outside the compared pair
 * changes their tie policy too. Exhausting Final evidence never falls back to the original Opening races.
 * Competitors with no Final scores retain an independently calculated Opening result; a Final score,
 * including its carry, places a competitor ahead of those who only have Opening scores.
 * <p>
 * Put authoritative fleet precedence before this rule and stable display ordering after it. Column scopes
 * are copied, scores and authoritative discards come from the prepared context, and completed event-wide
 * win evidence is retained only by the calculation-local resolver. No live event state is stored in the rule.
 * Create a new calculation after changing scores; the new result can reopen the pre-target tie policy.
 * All supplied Final columns contribute, including scores entered after a target-reaching race. The caller
 * owns that scope; this rule does not apply the different truncation policy of {@link FirstToWinRaceScope}.
 */
public class FirstToWinPointsStageRankingRule implements LeaderboardRankingRule {
    private final List<RaceColumn> finalColumns;
    private final RaceColumn openingPlaceColumn;
    private final int target;
    private final RankingResultDefinition<WinEvidence> wins;
    private final RankingResultDefinition<IndependentRankingResult> opening;

    public FirstToWinPointsStageRankingRule(final List<RaceColumn> finalColumns, final RaceColumn openingPlaceColumn,
            final int target, final List<RaceColumn> openingColumns) {
        if (target < 1) {
            throw new IllegalArgumentException("A win target must be positive");
        }
        this.finalColumns = Collections.unmodifiableList(new ArrayList<>(finalColumns));
        this.openingPlaceColumn = openingPlaceColumn;
        this.target = target;
        final List<RaceColumn> qualification = Collections.unmodifiableList(new ArrayList<>(openingColumns));
        opening = new RankingResultDefinition<>(context -> IndependentRankingResult.qualification(context, qualification));
        wins = new RankingResultDefinition<>(this::countWins);
    }

    @Override
    public int compare(final LeaderboardRankingRuleContext context, final LeaderboardRankComparison comparison) {
        final List<Pair<RaceColumn, Double>> first = finalScores(comparison.getO1TotalPoints());
        final List<Pair<RaceColumn, Double>> second = finalScores(comparison.getO2TotalPoints());
        final int participationComparison = DefaultLeaderboardRankingRules.compareParticipation(first.size(), second.size());
        final int result;
        if (participationComparison == 0) {
            if (first.isEmpty() && second.isEmpty()) {
                result = context.getResult(opening).compare(comparison.getO1(), comparison.getO2());
            } else {
                result = compareFinal(context, comparison.getO1(), first, comparison.getO2(), second);
            }
        } else {
            result = participationComparison;
        }
        return result;
    }

    private int compareFinal(final LeaderboardRankingRuleContext context, final Competitor first,
            final List<Pair<RaceColumn, Double>> firstScores, final Competitor second,
            final List<Pair<RaceColumn, Double>> secondScores) {
        final WinEvidence evidence = context.getResult(wins);
        final Map<Competitor, Integer> counts = evidence.counts;
        final Comparator<Double> scoreOrder = context.getScoringScheme().getScoreComparator(context.isNullScoresAreBetter());
        final int winsComparison = WinCountRanking.compare(counts.get(first), counts.get(second), target);
        final int totalComparison;
        if (winsComparison == 0) {
            totalComparison = scoreOrder.compare(sum(context, first, firstScores), sum(context, second, secondScores));
        } else {
            totalComparison = winsComparison;
        }
        final int openingComparison;
        if (totalComparison == 0 && openingPlaceColumn != null && finalColumns.contains(openingPlaceColumn)
                && !evidence.targetReached) {
            openingComparison = scoreOrder.compare(context.getTotalPoints(first, openingPlaceColumn),
                    context.getTotalPoints(second, openingPlaceColumn));
        } else {
            openingComparison = totalComparison;
        }
        final int bestScoresComparison;
        if (openingComparison == 0) {
            bestScoresComparison = RaceScoreTieBreaking.compareByBestScores(firstScores, context.getDiscardedRaceColumns(first),
                    secondScores, context.getDiscardedRaceColumns(second), /* includeDiscardedResults */ false,
                    (a, b) -> scoreOrder.compare(a.getB(), b.getB()), context.getScoringScheme(), context.isNullScoresAreBetter());
        } else {
            bestScoresComparison = openingComparison;
        }
        final int result;
        if (bestScoresComparison == 0) {
            result = RaceScoreTieBreaking.compareByLastRace(firstScores, secondScores,
                    context.getScoringScheme(), context.isNullScoresAreBetter());
        } else {
            result = bestScoresComparison;
        }
        return result;
    }

    private double sum(final LeaderboardRankingRuleContext context, final Competitor competitor,
            final List<Pair<RaceColumn, Double>> scores) {
        double result = 0;
        for (final Pair<RaceColumn, Double> score : scores) {
            final Double net = context.getNetPoints(competitor, score.getA());
            if (net != null) {
                result += net;
            }
        }
        return result;
    }

    private List<Pair<RaceColumn, Double>> finalScores(final Iterable<Pair<RaceColumn, Double>> scores) {
        final List<Pair<RaceColumn, Double>> result = new ArrayList<>();
        for (final Pair<RaceColumn, Double> score : scores) {
            if (finalColumns.contains(score.getA())) {
                result.add(score);
            }
        }
        return result;
    }

    private WinEvidence countWins(final LeaderboardRankingRuleContext context) {
        final Map<Competitor, Integer> result = new HashMap<>();
        for (final Competitor competitor : context.getCapturedLeaderboard().getCompetitors()) {
            result.put(competitor, /* value */ 0);
        }
        for (final RaceColumn column : finalColumns) {
            final Function<Competitor, Double> points = sailor -> context.getScoringScheme().isValidInNetScore(
                    context.getCapturedLeaderboard(), column, sailor, context.getTimePoint())
                            ? context.getTotalPoints(sailor, column) : null;
            final Optional<Map<Competitor, Integer>> prepared = context.getScoringScheme().prepareWinCounts(
                    context.getCapturedLeaderboard(), column, context.getTimePoint(), points, context.getTrackingCache());
            for (final Map.Entry<Competitor, Integer> entry : result.entrySet()) {
                final Competitor competitor = entry.getKey();
                final int count = prepared.isPresent() ? prepared.get().get(competitor)
                        : context.getScoringScheme().getWinCount(context.getCapturedLeaderboard(), competitor, column,
                                points.apply(competitor), context.getTimePoint(), points, context.getTrackingCache());
                entry.setValue(entry.getValue() + count);
            }
        }
        return new WinEvidence(Collections.unmodifiableMap(result), result.values().stream().anyMatch(count -> count >= target));
    }

    private static class WinEvidence {
        private final Map<Competitor, Integer> counts;
        private final boolean targetReached;

        private WinEvidence(final Map<Competitor, Integer> counts, final boolean targetReached) {
            this.counts = counts;
            this.targetReached = targetReached;
        }
    }
}
