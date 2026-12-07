package com.sap.sailing.domain.leaderboard.impl;

import java.util.List;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sse.common.Util.Pair;

/**
 * Evidence for one ordered pair of competitors, prepared before applying ranking rules.
 * Score lists retain race order; totals are unweighted whereas net scores already include factors
 * and supplied discard decisions. Medal subtotals exclude carry-forward columns. Fleet precedence
 * may stop preparation early, so a non-zero {@link #result} must be used before any other evidence.
 * This object is confined to one comparison and is never retained as a leaderboard-wide cache.
 */
class RankComparison {
    final Competitor o1;
    final Competitor o2;
    final int result;
    final int defaultFleetBasedComparisonResult;
    final List<Pair<RaceColumn, Double>> o1Scores;
    final List<Pair<RaceColumn, Double>> o1TotalPoints;
    final double o1ScoreSum;
    final List<Pair<RaceColumn, Double>> o1ScoringMedalRaces;
    final Double o1MedalRaceScoreSum;
    final Double o1CarryForwardScoreInMedals;
    final List<Pair<RaceColumn, Double>> o2Scores;
    final List<Pair<RaceColumn, Double>> o2TotalPoints;
    final double o2ScoreSum;
    final List<Pair<RaceColumn, Double>> o2ScoringMedalRaces;
    final Double o2MedalRaceScoreSum;
    final Double o2CarryForwardScoreInMedals;
    final int numberOfMedalRacesWonO1;
    final int numberOfMedalRacesWonO2;
    final int zeroBasedIndexOfLastMedalSeriesInWhichO1Scored;
    final int zeroBasedIndexOfLastMedalSeriesInWhichO2Scored;

    RankComparison(final Competitor o1,
            final Competitor o2,
            final int result,
            final int defaultFleetBasedComparisonResult,
            final List<Pair<RaceColumn, Double>> o1Scores,
            final List<Pair<RaceColumn, Double>> o1TotalPoints,
            final double o1ScoreSum,
            final List<Pair<RaceColumn, Double>> o1ScoringMedalRaces,
            final Double o1MedalRaceScoreSum,
            final Double o1CarryForwardScoreInMedals,
            final List<Pair<RaceColumn, Double>> o2Scores,
            final List<Pair<RaceColumn, Double>> o2TotalPoints,
            final double o2ScoreSum,
            final List<Pair<RaceColumn, Double>> o2ScoringMedalRaces,
            final Double o2MedalRaceScoreSum,
            final Double o2CarryForwardScoreInMedals,
            final int numberOfMedalRacesWonO1,
            final int numberOfMedalRacesWonO2,
            final int zeroBasedIndexOfLastMedalSeriesInWhichO1Scored,
            final int zeroBasedIndexOfLastMedalSeriesInWhichO2Scored) {
        this.o1 = o1;
        this.o2 = o2;
        this.result = result;
        this.defaultFleetBasedComparisonResult = defaultFleetBasedComparisonResult;
        this.o1Scores = o1Scores;
        this.o1TotalPoints = o1TotalPoints;
        this.o1ScoreSum = o1ScoreSum;
        this.o1ScoringMedalRaces = o1ScoringMedalRaces;
        this.o1MedalRaceScoreSum = o1MedalRaceScoreSum;
        this.o1CarryForwardScoreInMedals = o1CarryForwardScoreInMedals;
        this.o2Scores = o2Scores;
        this.o2TotalPoints = o2TotalPoints;
        this.o2ScoreSum = o2ScoreSum;
        this.o2ScoringMedalRaces = o2ScoringMedalRaces;
        this.o2MedalRaceScoreSum = o2MedalRaceScoreSum;
        this.o2CarryForwardScoreInMedals = o2CarryForwardScoreInMedals;
        this.numberOfMedalRacesWonO1 = numberOfMedalRacesWonO1;
        this.numberOfMedalRacesWonO2 = numberOfMedalRacesWonO2;
        this.zeroBasedIndexOfLastMedalSeriesInWhichO1Scored = zeroBasedIndexOfLastMedalSeriesInWhichO1Scored;
        this.zeroBasedIndexOfLastMedalSeriesInWhichO2Scored = zeroBasedIndexOfLastMedalSeriesInWhichO2Scored;
    }
}
