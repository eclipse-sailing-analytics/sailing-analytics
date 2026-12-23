package com.sap.sailing.domain.leaderboard.impl;

import java.util.Collections;
import java.util.function.BiFunction;
import java.util.function.Supplier;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.leaderboard.Leaderboard;
import com.sap.sailing.domain.leaderboard.LeaderboardRankComparison;
import com.sap.sailing.domain.leaderboard.RegattaLeaderboardWithOtherTieBreakingLeaderboard;
import com.sap.sailing.domain.leaderboard.ScoringScheme;
import com.sap.sailing.domain.tracking.WindLegTypeAndLegBearingAndORCPerformanceCurveCache;
import com.sap.sse.common.TimePoint;
import com.sap.sse.common.Util;
import com.sap.sse.common.Util.Pair;

/**
 * Compatibility decision sequence for scoring schemes that have not opted into composed ranking.
 * Preparation is shared with {@link ComposedLeaderboardTotalRankCalculation}, but each legacy callback
 * is still invoked in its historical order, including optional wins, carry and other-leaderboard rules.
 * Keeping this adapter separate lets specialized schemes retain their overrides during migration.
 * The {@link LeaderboardRankComparison} score sequences are passed directly as {@link Iterable}s to the
 * {@link ScoringScheme} callbacks, which share the same no-mutation contract as composed ranking rules.
 */
class LegacyLeaderboardTotalRankCalculation extends AbstractLeaderboardTotalRankCalculation {
    LegacyLeaderboardTotalRankCalculation(final Leaderboard leaderboard, final Supplier<Leaderboard> leaderboardAccessor,
            final TimePoint timePoint, final ScoringScheme scoringScheme, final boolean nullScoresAreBetter,
            final Iterable<RaceColumn> raceColumnsToConsider,
            final BiFunction<Competitor, RaceColumn, Double> totalPointsSupplier,
            final WindLegTypeAndLegBearingAndORCPerformanceCurveCache cache) {
        super(leaderboard, leaderboardAccessor, timePoint, scoringScheme, nullScoresAreBetter,
                raceColumnsToConsider, totalPointsSupplier, cache);
    }

    @Override
    int comparePreparedScores(final LeaderboardRankComparison comparison) {
        // A non-zero fleet result ends the comparison: preparation may have stopped before later columns.
        // Only competitor identities and this result are then readable; all other evidence must remain unused.
        int result = comparison.getPreemptiveFleetComparisonResult();
        if (result == 0) {
            result = scoringScheme.compareByMedalRaceParticipation(comparison.getZeroBasedIndexOfLastMedalSeriesInWhichO1Scored(), comparison.getZeroBasedIndexOfLastMedalSeriesInWhichO2Scored());
        }
        if (result == 0) {
            result = comparison.getProvisionalFleetResult();
            if (result == 0) {
                // now count the races in which they scored; if they scored in a different number of races, prefer the
                // competitor who scored more often; otherwise, prefer the competitor who has a better score sum; if score sums are equal,
                // break tie by sorting scores and looking for the first score difference.
                result = scoringScheme.compareByNumberOfRacesScored(Util.size(comparison.getO1Scores()), Util.size(comparison.getO2Scores()));
                if (result == 0) {
                    if (scoringScheme.isMedalWinAmountCriteria()) {
                        // if one reaches the target amount of races won then this has priority, else proceed with normal
                        // points-based scoring (e.g., not enough races yet)
                        result = scoringScheme.compareByMedalRacesWon(comparison.getNumberOfMedalRacesWonO1(), comparison.getNumberOfMedalRacesWonO2());
                    }
                    if (result == 0) {
                        result = scoringScheme.compareByScoreSum(comparison.getO1(), comparison.getO1Scores(), comparison.getO1ScoreSum(), comparison.getO2(), comparison.getO2Scores(), comparison.getO2ScoreSum(), nullScoresAreBetter,
                                comparison.getZeroBasedIndexOfLastMedalSeriesInWhichO1Scored() >= 0 || comparison.getZeroBasedIndexOfLastMedalSeriesInWhichO2Scored() >= 0,
                                competitorsRankedByOpeningSeries);
                        if (result == 0) {
                            if (scoringScheme.isCarryForwardInMedalsCriteria()) {
                                result = scoringScheme.compareBySingleRaceColumnScore(comparison.getO1CarryForwardScoreInMedals(),
                                        comparison.getO2CarryForwardScoreInMedals(), nullScoresAreBetter);
                            }
                            if (result == 0) {
                                result = scoringScheme.compareByLastMedalRacesCriteria(comparison.getO1(), comparison.getO1Scores(), comparison.getO2(), comparison.getO2Scores(), nullScoresAreBetter, leaderboard,
                                        raceColumnsToConsider,
                                        (final Competitor competitor, final RaceColumn raceColumn)->totalPointsCache.get(new Pair<>(competitor, raceColumn)), cache, timePoint,
                                        comparison.getZeroBasedIndexOfLastMedalSeriesInWhichO1Scored(), comparison.getNumberOfMedalRacesWonO1(), comparison.getNumberOfMedalRacesWonO2());
                                if (result == 0) {
                                    result = scoringScheme.compareByMedalRaceScore(comparison.getO1(), comparison.getO2(), comparison.getO1MedalRaceScoreSum(),
                                            comparison.getO2MedalRaceScoreSum(), comparison.getO1ScoringMedalRaces(), comparison.getO2ScoringMedalRaces(), timePoint,
                                            leaderboard, Collections.unmodifiableMap(discardedRaceColumnsPerCompetitor),
                                            (final Competitor competitor1, final RaceColumn raceColumn1) -> totalPointsCache
                                                    .get(new Pair<>(competitor1, raceColumn1)),
                                            nullScoresAreBetter, cache);
                                    if (result == 0) {
                                        result = scoringScheme.compareByBetterScore(comparison.getO1(), comparison.getO1TotalPoints(),
                                                                                    comparison.getO2(), comparison.getO2TotalPoints(),
                                                                                    raceColumnsToConsider, nullScoresAreBetter, timePoint,
                                                                                    leaderboard,
                                                                                    Collections.unmodifiableMap(discardedRaceColumnsPerCompetitor),
                                                                                    (final Competitor competitor1, final RaceColumn raceColumn1) -> totalPointsCache.get(new Pair<>(competitor1, raceColumn1)),
                                                                                    cache);
                                        if (result == 0) {
                                            // compare by last race:
                                            result = scoringScheme.compareByLastRace(comparison.getO1TotalPoints(), comparison.getO2TotalPoints(), nullScoresAreBetter, comparison.getO1(), comparison.getO2(), timePoint, cache);
                                            if (result == 0) {
                                                result = scoringScheme.compareByLatestRegattaInMetaLeaderboard(getLeaderboard(), comparison.getO1(), comparison.getO2(), timePoint);
                                                if (result == 0) {
                                                    if (getLeaderboard() instanceof RegattaLeaderboardWithOtherTieBreakingLeaderboard) {
                                                        result = scoringScheme.compareByOtherTieBreakingLeaderboard(
                                                                (RegattaLeaderboardWithOtherTieBreakingLeaderboard) getLeaderboard(), comparison.getO1(), comparison.getO2(), timePoint);
                                                    }
                                                    if (result == 0) {
                                                        result = compareByArbitraryButStableCriteria(comparison.getO1(), comparison.getO2());
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        return result;
    }
}
