package com.sap.sailing.domain.leaderboard.impl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.leaderboard.LeaderboardRankComparison;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingRule;
import com.sap.sailing.domain.leaderboard.RankingResultDefinition;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingRuleContext;
import com.sap.sse.common.Util.Pair;

/**
 * Ranks a points-based Final with an explicitly bound reduced-Qualification carry. Unlike the
 * win-target Final in {@link FirstToWinPointsStageRankingRule}, every selected Final race remains
 * a points contribution. The carry contributes only to the overall Final total, never to the
 * Finals subtotal or Appendix A8 tie vectors. The supplied fallback is an independent sporting
 * Qualification result; compressed carry points cannot stand in for that ranking.
 * <p>
 * {@link TiePolicy} selects the decisions after equal carry-inclusive totals. A8.1 compares
 * best-to-worst Final scores; A8.2 compares the same race columns from last to first. Missing
 * scores stay attached to their race, using the context's missing-score preference. Authoritative
 * discards and weighting are inputs; {@link LowPointReducedPointsDinghy} validates its no-discard,
 * factor-one Finals before constructing this rule.
 * <p>
 * Registration alone does not activate Finals. Once any selected Final column, including the
 * carry, has a valid score, all competitors assigned to those columns or having such scores
 * rank ahead of non-finalists. This event-wide decision protects an assigned finalist whose live
 * score has not arrived. Scored finalists precede wholly unscored finalists; the latter and all
 * non-finalists use Qualification. Only selected columns participate in activation and membership,
 * so a historical Qualification-only view cannot see future Finals assignments or scores.
 * Place authoritative fleet precedence before this rule and stable display ordering after it.
 * All evidence is calculation-local and Qualification remains lazy until it is actually needed.
 */
public class ReducedPointsFinalsRankingRule implements LeaderboardRankingRule {
    /** Ordered sporting decisions after an equal carry-inclusive Final total. */
    public enum TiePolicy {
        A8, SUM_THEN_A8, A82_ONLY
    }

    private final List<RaceColumn> finalColumns;
    private final List<RaceColumn> sailedColumns;
    private final TiePolicy tiePolicy;
    private final RankingResultDefinition<IndependentRankingResult> qualification;
    private final RankingResultDefinition<Set<Competitor>> finalists;

    public ReducedPointsFinalsRankingRule(final List<RaceColumn> finalColumns, final RaceColumn carryColumn,
            final TiePolicy tiePolicy, final RankingResultDefinition<IndependentRankingResult> qualification) {
        this.finalColumns = Collections.unmodifiableList(new ArrayList<>(finalColumns));
        final List<RaceColumn> sailed = new ArrayList<>(finalColumns);
        sailed.remove(carryColumn);
        this.sailedColumns = Collections.unmodifiableList(sailed);
        this.tiePolicy = tiePolicy;
        this.qualification = qualification;
        finalists = new RankingResultDefinition<>(this::findFinalists);
    }

    @Override
    public int compare(final LeaderboardRankingRuleContext context, final LeaderboardRankComparison comparison) {
        final Competitor first = comparison.getO1();
        final Competitor second = comparison.getO2();
        final Set<Competitor> members = context.getResult(finalists);
        final boolean firstIsFinalist = members.contains(first);
        final boolean secondIsFinalist = members.contains(second);
        final int membershipComparison = Boolean.compare(secondIsFinalist, firstIsFinalist);
        final int finalsComparison;
        if (membershipComparison == 0 && firstIsFinalist) {
            final boolean firstHasScore = hasScore(context, first);
            final boolean secondHasScore = hasScore(context, second);
            final int participationComparison = Boolean.compare(secondHasScore, firstHasScore);
            if (participationComparison == 0 && firstHasScore) {
                finalsComparison = compareFinals(context, first, second);
            } else {
                finalsComparison = participationComparison;
            }
        } else {
            finalsComparison = membershipComparison;
        }
        final int result;
        if (finalsComparison == 0) {
            result = context.getResult(qualification).compare(first, second);
        } else {
            result = finalsComparison;
        }
        return result;
    }

    private int compareFinals(final LeaderboardRankingRuleContext context, final Competitor first, final Competitor second) {
        final Comparator<Double> scoreOrder = context.getScoringScheme().getScoreComparator(context.isNullScoresAreBetter());
        final int totalComparison = scoreOrder.compare(sum(context, first, finalColumns), sum(context, second, finalColumns));
        final int subtotalComparison;
        if (totalComparison == 0 && tiePolicy == TiePolicy.SUM_THEN_A8) {
            subtotalComparison = scoreOrder.compare(sum(context, first, sailedColumns), sum(context, second, sailedColumns));
        } else {
            subtotalComparison = totalComparison;
        }
        final int bestScoresComparison;
        if (subtotalComparison == 0 && tiePolicy != TiePolicy.A82_ONLY) {
            // Equal column vectors retain missing values; never pair scores from different Finals by omission.
            bestScoresComparison = RaceScoreTieBreaking.compareByBestScores(scores(context, first), context.getDiscardedRaceColumns(first),
                    scores(context, second), context.getDiscardedRaceColumns(second), /* includeDiscardedResults */ false,
                    (a, b) -> scoreOrder.compare(a.getB(), b.getB()), context.getScoringScheme(), context.isNullScoresAreBetter());
        } else {
            bestScoresComparison = subtotalComparison;
        }
        final int result;
        if (bestScoresComparison == 0) {
            result = ReverseRaceColumnComparison.compare(sailedColumns, first, second,
                    (competitor, column) -> validScore(context, competitor, column), scoreOrder);
        } else {
            result = bestScoresComparison;
        }
        return result;
    }

    private List<Pair<RaceColumn, Double>> scores(final LeaderboardRankingRuleContext context, final Competitor competitor) {
        final List<Pair<RaceColumn, Double>> result = new ArrayList<>();
        for (final RaceColumn column : sailedColumns) {
            result.add(new Pair<>(column, validScore(context, competitor, column)));
        }
        return result;
    }

    private double sum(final LeaderboardRankingRuleContext context, final Competitor competitor, final List<RaceColumn> columns) {
        double result = 0;
        for (final RaceColumn column : columns) {
            if (validScore(context, competitor, column) != null) {
                final Double net = context.getNetPoints(competitor, column);
                if (net != null) {
                    result += net;
                }
            }
        }
        return result;
    }

    private Double validScore(final LeaderboardRankingRuleContext context, final Competitor competitor, final RaceColumn column) {
        return context.getScoringScheme().isValidInNetScore(context.getLeaderboard(), column, competitor, context.getTimePoint())
                ? context.getTotalPoints(competitor, column) : null;
    }

    private boolean hasScore(final LeaderboardRankingRuleContext context, final Competitor competitor) {
        boolean result = false;
        for (final RaceColumn column : finalColumns) {
            result |= validScore(context, competitor, column) != null;
        }
        return result;
    }

    private Set<Competitor> findFinalists(final LeaderboardRankingRuleContext context) {
        final Set<Competitor> result = new HashSet<>();
        boolean active = false;
        for (final Competitor competitor : context.getCapturedLeaderboard().getCompetitors()) {
            final boolean scored = hasScore(context, competitor);
            active |= scored;
            boolean assigned = false;
            for (final RaceColumn column : finalColumns) {
                assigned |= column.getFleetOfCompetitor(competitor) != null;
            }
            if (scored || assigned) {
                result.add(competitor);
            }
        }
        return active ? Collections.unmodifiableSet(result) : Collections.emptySet();
    }
}
