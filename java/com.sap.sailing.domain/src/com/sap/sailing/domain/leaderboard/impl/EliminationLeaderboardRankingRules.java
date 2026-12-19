package com.sap.sailing.domain.leaderboard.impl;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.leaderboard.LeaderboardRankComparison;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingRule;
import com.sap.sailing.domain.leaderboard.RankingRuleContext;

/**
 * Reusable decisions for the historical win-based and directly promoted elimination formats.
 * These rules follow the same authoritative-fleet prerequisite as {@link DefaultLeaderboardRankingRules}.
 * Points, penalties, carries, resets and participation have already been prepared. Missing results and
 * the distinction between the captured leaderboard and comparison-time leaderboard remain unchanged.
 * <p>
 * Some legacy decisions deliberately retain a scheme callback: in particular iQFOiL recursively consults
 * preceding stages, whereas Kite resolves a heat result before interleaving heats. Exposing these as separate
 * rules keeps that choice in the preset's composition and lets a new format supply a direct Qualification
 * fallback without inheriting either historical choice. No rule owns mutable per-calculation state.
 */
public class EliminationLeaderboardRankingRules {
    /**
     * Legacy stage activation, including carry-only participation, uses the same stage-order decision as
     * explicit promotion ladders with no additional bypass entitlement. The prepared stage indices retain
     * each old preset's participation callback; new formats supply their event-wide evidence instead.
     */
    public static final LeaderboardRankingRule LEGACY_REACHED_STAGE = (context, scores) ->
            DirectQualificationPromotions.compareReachedStages(scores.getZeroBasedIndexOfLastMedalSeriesInWhichO1Scored(),
                    scores.getZeroBasedIndexOfLastMedalSeriesInWhichO2Scored(), /* firstQualificationRank */ Integer.MAX_VALUE,
                    /* secondQualificationRank */ Integer.MAX_VALUE, stage -> 0);

    /** Historical first-to-two target gate; ordinary provisional point totals decide below the target. */
    public static final LeaderboardRankingRule TWO_WIN_TARGET = (context, scores) -> WinCountRanking.compare(
            scores.getNumberOfMedalRacesWonO1(), scores.getNumberOfMedalRacesWonO2(), /* minimumWinsToCompare */ 2);

    /** Historical first-to-two carry-score tie breaker; missing carry values rank last. */
    public static final LeaderboardRankingRule CARRY_SCORE = (context, scores) -> context.getScoringScheme()
            .compareBySingleRaceColumnScore(scores.getO1CarryForwardScoreInMedals(), scores.getO2CarryForwardScoreInMedals(),
                    context.isNullScoresAreBetter());

    /**
     * Historical first-to-two Medal callback. Its reverse-iterator adapter is deliberately retained: changing
     * it to an indexed reverse traversal would alter existing equal-total results (the unflagged carry regression).
     * New formats use {@link ReverseRaceColumnComparison} with an explicit column scope instead.
     */
    public static final LeaderboardRankingRule LAST_SCORED_MEDAL_RACE = EliminationLeaderboardRankingRules::compareMedalResult;

    /** Points rank Opening-only competitors; a win-based Medal heat has its own complete result rule. */
    public static final LeaderboardRankingRule OPENING_POINTS = (context, scores) -> hasMedalStage(scores) ? 0
            : DefaultLeaderboardRankingRules.TOTAL_POINTS.compare(context, scores);

    /** Heat-local wins, reverse race scores and Opening result, followed by cross-heat rank interleaving. */
    public static final LeaderboardRankingRule MEDAL_HEAT_RESULT = EliminationLeaderboardRankingRules::compareMedalResult;

    /** iQFOiL point totals with direct-entry protection when competitors last scored in different stages. */
    public static final LeaderboardRankingRule PROMOTION_AWARE_POINTS = (context, scores) -> context.getScoringScheme()
            .compareByScoreSum(scores.getO1(), scores.getO1Scores(), scores.getO1ScoreSum(),
                    scores.getO2(), scores.getO2Scores(), scores.getO2ScoreSum(), context.isNullScoresAreBetter(),
                    hasMedalStage(scores), context::getOpeningSeriesRanks);

    /**
     * The preset's explicit stage fallback: historical iQFOiL consults preceding stages; Kite consults Opening.
     * With no Medal scores the callback applies Opening A8.1, or returns zero in an A8.2-only preset.
     * Supplied discard sets are retained; this bridge does not select a tie-only discard budget.
     */
    public static final LeaderboardRankingRule STAGE_FALLBACK_OR_BEST_SCORES = (context, scores) -> {
        final Map<Competitor, Set<RaceColumn>> discards = new HashMap<>();
        discards.put(scores.getO1(), context.getDiscardedRaceColumns(scores.getO1()));
        discards.put(scores.getO2(), context.getDiscardedRaceColumns(scores.getO2()));
        return context.getScoringScheme().compareByBetterScore(scores.getO1(), scores.getO1TotalPoints(),
                scores.getO2(), scores.getO2TotalPoints(), context.getRaceColumns(), context.isNullScoresAreBetter(),
                context.getTimePoint(), context.getCapturedLeaderboard(), discards, context::getTotalPoints,
                context.getTrackingCache());
    };

    private EliminationLeaderboardRankingRules() {
    }

    private static boolean hasMedalStage(final LeaderboardRankComparison scores) {
        return scores.getZeroBasedIndexOfLastMedalSeriesInWhichO1Scored() >= 0
                || scores.getZeroBasedIndexOfLastMedalSeriesInWhichO2Scored() >= 0;
    }

    private static int compareMedalResult(final RankingRuleContext context, final LeaderboardRankComparison scores) {
        return context.getScoringScheme().compareByLastMedalRacesCriteria(scores.getO1(), scores.getO1Scores(),
                scores.getO2(), scores.getO2Scores(), context.isNullScoresAreBetter(), context.getCapturedLeaderboard(),
                context.getRaceColumns(), context::getTotalPoints, context.getTrackingCache(), context.getTimePoint(),
                scores.getZeroBasedIndexOfLastMedalSeriesInWhichO1Scored(),
                scores.getNumberOfMedalRacesWonO1(), scores.getNumberOfMedalRacesWonO2());
    }
}
