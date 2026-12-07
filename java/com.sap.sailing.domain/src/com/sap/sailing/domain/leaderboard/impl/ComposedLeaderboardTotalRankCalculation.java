package com.sap.sailing.domain.leaderboard.impl;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Supplier;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.leaderboard.Leaderboard;
import com.sap.sailing.domain.leaderboard.ScoringScheme;
import com.sap.sailing.domain.leaderboard.impl.LeaderboardRankingRule.ScoreScope;
import com.sap.sailing.domain.tracking.WindLegTypeAndLegBearingAndORCPerformanceCurveCache;
import com.sap.sse.common.TimePoint;
import com.sap.sse.common.Util.Pair;

/**
 * Executes an ordered composition of ranking rules for the two ordinary LowPoint presets. The same
 * calculation serves both presets; their configuration differs only by the presence of best-score
 * (Racing Rules of Sailing A8.1) comparisons at the Medal and overall scopes. Configuration is resolved
 * once, when {@link LeaderboardTotalRankCalculation#create} explicitly selects an ordinary preset.
 * LowPoint subclasses continue through {@link LegacyLeaderboardTotalRankCalculation} until they opt in
 * separately, so an inherited preset name cannot silently discard their overridden callbacks.
 * <p>
 * Existing leaderboard, Series and race-column settings remain authoritative. Shared preparation
 * supplies weighted net points, original total points, discard decisions, resets and fleet evidence.
 * Point assignment, penalties, score validity, factors and numerical score comparison are still
 * adapted from {@link ScoringScheme}; this class migrates ranking policy, not those responsibilities.
 * There is no persisted configuration or long-lived policy cache here.
 */
class ComposedLeaderboardTotalRankCalculation extends AbstractLeaderboardTotalRankCalculation {
    /** Immutable preset compositions; their rules are stateless and shared by all calculations. */
    enum RankingPolicy {
        LOW_POINT(/* useBestScoreTieBreak */ true), A82_ONLY(/* useBestScoreTieBreak */ false);

        private final LeaderboardRankingRule[] rules;

        RankingPolicy(final boolean useBestScoreTieBreak) {
            final List<LeaderboardRankingRule> resolvedRules = new ArrayList<>(Arrays.asList(
                    LeaderboardRankingRule.AUTHORITATIVE_FLEETS, LeaderboardRankingRule.LATEST_MEDAL_STAGE,
                    LeaderboardRankingRule.PROVISIONAL_FLEETS, LeaderboardRankingRule.PARTICIPATION,
                    LeaderboardRankingRule.TOTAL_POINTS, LeaderboardRankingRule.MEDAL_POINTS));
            if (useBestScoreTieBreak) {
                resolvedRules.add(LeaderboardRankingRule.MEDAL_BEST_SCORES);
                resolvedRules.add(LeaderboardRankingRule.OVERALL_BEST_SCORES);
            }
            resolvedRules.add(LeaderboardRankingRule.LAST_RACE);
            resolvedRules.add(LeaderboardRankingRule.STABLE_DISPLAY_ORDER);
            rules = resolvedRules.toArray(new LeaderboardRankingRule[resolvedRules.size()]);
        }
    }

    private final RankingPolicy policy;

    ComposedLeaderboardTotalRankCalculation(final Leaderboard leaderboard, final Supplier<Leaderboard> leaderboardAccessor,
            final TimePoint timePoint, final ScoringScheme scoringScheme, final boolean nullScoresAreBetter,
            final Iterable<RaceColumn> raceColumnsToConsider,
            final BiFunction<Competitor, RaceColumn, Double> totalPointsSupplier,
            final WindLegTypeAndLegBearingAndORCPerformanceCurveCache cache,
            final RankingPolicy policy) {
        super(leaderboard, leaderboardAccessor, timePoint, scoringScheme, nullScoresAreBetter,
                raceColumnsToConsider, totalPointsSupplier, cache);
        this.policy = policy;
    }

    @Override
    int comparePreparedScores(final RankComparison comparison) {
        int result = 0;
        for (final LeaderboardRankingRule rule : policy.rules) {
            result = rule.compare(this, comparison);
            if (result != 0) {
                break;
            }
        }
        return result;
    }

    int compareByBestScores(final RankComparison comparison, final ScoreScope scope) {
        int result = 0;
        // Preserve the legacy Medal applicability test, including its ordered-pair asymmetry.
        if (scope == ScoreScope.ALL_VALID_RACES || comparison.o1ScoringMedalRaces.size() > 1) {
            final List<Pair<RaceColumn, Double>> scores1 = scope == ScoreScope.ALL_VALID_RACES
                    ? comparison.o1TotalPoints : getUnweightedScores(comparison.o1, comparison.o1ScoringMedalRaces);
            final List<Pair<RaceColumn, Double>> scores2 = scope == ScoreScope.ALL_VALID_RACES
                    ? comparison.o2TotalPoints : getUnweightedScores(comparison.o2, comparison.o2ScoringMedalRaces);
            result = RaceScoreTieBreaking.compareByBestScores(scores1, discardedRaceColumnsPerCompetitor.get(comparison.o1),
                    scores2, discardedRaceColumnsPerCompetitor.get(comparison.o2), /* includeDiscardedResults */ false,
                    (final Pair<RaceColumn, Double> score1, final Pair<RaceColumn, Double> score2) -> scoringScheme.getScoreComparator(nullScoresAreBetter).compare(score1.getB(), score2.getB()),
                    scoringScheme, nullScoresAreBetter);
        }
        return result;
    }

    private List<Pair<RaceColumn, Double>> getUnweightedScores(final Competitor competitor,
            final List<Pair<RaceColumn, Double>> weightedScores) {
        final List<Pair<RaceColumn, Double>> result = new ArrayList<>();
        for (final Pair<RaceColumn, Double> score : weightedScores) {
            result.add(new Pair<>(score.getA(), totalPointsCache.get(new Pair<>(competitor, score.getA()))));
        }
        return result;
    }
}
