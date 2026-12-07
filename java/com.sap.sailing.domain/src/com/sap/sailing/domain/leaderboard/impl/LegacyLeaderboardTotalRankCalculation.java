package com.sap.sailing.domain.leaderboard.impl;

import java.util.Collections;
import java.util.function.BiFunction;
import java.util.function.Supplier;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.leaderboard.Leaderboard;
import com.sap.sailing.domain.leaderboard.RegattaLeaderboardWithOtherTieBreakingLeaderboard;
import com.sap.sailing.domain.leaderboard.ScoringScheme;
import com.sap.sailing.domain.tracking.WindLegTypeAndLegBearingAndORCPerformanceCurveCache;
import com.sap.sse.common.TimePoint;
import com.sap.sse.common.Util.Pair;

/**
 * Compatibility decision sequence for scoring schemes that have not opted into composed ranking.
 * Preparation is shared with {@link ComposedLeaderboardTotalRankCalculation}, but each legacy callback
 * is still invoked in its historical order, including optional wins, carry and other-leaderboard rules.
 * Keeping this adapter separate lets specialized schemes retain their overrides during migration.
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
    int comparePreparedScores(final RankComparison comparison) {
        int result = comparison.result;
        if (result == 0) {
            result = scoringScheme.compareByMedalRaceParticipation(comparison.zeroBasedIndexOfLastMedalSeriesInWhichO1Scored, comparison.zeroBasedIndexOfLastMedalSeriesInWhichO2Scored);
        }
        if (result == 0) {
            result = comparison.defaultFleetBasedComparisonResult;
            if (result == 0) {
                // now count the races in which they scored; if they scored in a different number of races, prefer the
                // competitor who scored more often; otherwise, prefer the competitor who has a better score sum; if score sums are equal,
                // break tie by sorting scores and looking for the first score difference.
                result = scoringScheme.compareByNumberOfRacesScored(comparison.o1Scores.size(), comparison.o2Scores.size());
                if (result == 0) {
                    if (scoringScheme.isMedalWinAmountCriteria()) {
                        // if one reaches the target amount of races won then this has priority, else proceed with normal
                        // points-based scoring (e.g., not enough races yet)
                        result = scoringScheme.compareByMedalRacesWon(comparison.numberOfMedalRacesWonO1, comparison.numberOfMedalRacesWonO2);
                    }
                    if (result == 0) {
                        result = scoringScheme.compareByScoreSum(comparison.o1, comparison.o1Scores, comparison.o1ScoreSum, comparison.o2, comparison.o2Scores, comparison.o2ScoreSum, nullScoresAreBetter,
                                comparison.zeroBasedIndexOfLastMedalSeriesInWhichO1Scored >= 0 || comparison.zeroBasedIndexOfLastMedalSeriesInWhichO2Scored >= 0,
                                competitorsRankedByOpeningSeries);
                        if (result == 0) {
                            if (scoringScheme.isCarryForwardInMedalsCriteria()) {
                                result = scoringScheme.compareBySingleRaceColumnScore(comparison.o1CarryForwardScoreInMedals,
                                        comparison.o2CarryForwardScoreInMedals, nullScoresAreBetter);
                            }
                            if (result == 0) {
                                result = scoringScheme.compareByLastMedalRacesCriteria(comparison.o1, comparison.o1Scores, comparison.o2, comparison.o2Scores, nullScoresAreBetter, leaderboard,
                                        raceColumnsToConsider,
                                        (final Competitor competitor, final RaceColumn raceColumn)->totalPointsCache.get(new Pair<>(competitor, raceColumn)), cache, timePoint,
                                        comparison.zeroBasedIndexOfLastMedalSeriesInWhichO1Scored, comparison.numberOfMedalRacesWonO1, comparison.numberOfMedalRacesWonO2);
                                if (result == 0) {
                                    result = scoringScheme.compareByMedalRaceScore(comparison.o1, comparison.o2, comparison.o1MedalRaceScoreSum,
                                            comparison.o2MedalRaceScoreSum, comparison.o1ScoringMedalRaces, comparison.o2ScoringMedalRaces, timePoint,
                                            leaderboard, Collections.unmodifiableMap(discardedRaceColumnsPerCompetitor),
                                            (final Competitor competitor1, final RaceColumn raceColumn1) -> totalPointsCache
                                                    .get(new Pair<>(competitor1, raceColumn1)),
                                            nullScoresAreBetter, cache);
                                    if (result == 0) {
                                        result = scoringScheme.compareByBetterScore(comparison.o1, Collections.unmodifiableList(comparison.o1TotalPoints),
                                                                                    comparison.o2, Collections.unmodifiableList(comparison.o2TotalPoints),
                                                                                    raceColumnsToConsider, nullScoresAreBetter, timePoint,
                                                                                    leaderboard,
                                                                                    Collections.unmodifiableMap(discardedRaceColumnsPerCompetitor),
                                                                                    (final Competitor competitor1, final RaceColumn raceColumn1) -> totalPointsCache.get(new Pair<>(competitor1, raceColumn1)),
                                                                                    cache);
                                        if (result == 0) {
                                            // compare by last race:
                                            result = scoringScheme.compareByLastRace(comparison.o1TotalPoints, comparison.o2TotalPoints, nullScoresAreBetter, comparison.o1, comparison.o2, timePoint, cache);
                                            if (result == 0) {
                                                result = scoringScheme.compareByLatestRegattaInMetaLeaderboard(getLeaderboard(), comparison.o1, comparison.o2, timePoint);
                                                if (result == 0) {
                                                    if (getLeaderboard() instanceof RegattaLeaderboardWithOtherTieBreakingLeaderboard) {
                                                        result = scoringScheme.compareByOtherTieBreakingLeaderboard(
                                                                (RegattaLeaderboardWithOtherTieBreakingLeaderboard) getLeaderboard(), comparison.o1, comparison.o2, timePoint);
                                                    }
                                                    if (result == 0) {
                                                        result = compareByArbitraryButStableCriteria(comparison.o1, comparison.o2);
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
