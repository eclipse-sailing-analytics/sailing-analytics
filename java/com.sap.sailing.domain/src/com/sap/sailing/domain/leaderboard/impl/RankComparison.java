package com.sap.sailing.domain.leaderboard.impl;

import java.util.Collections;
import java.util.List;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.leaderboard.LeaderboardRankComparison;
import com.sap.sse.common.Util.Pair;

/**
 * Internal storage for the pair-specific evidence specified by {@link LeaderboardRankComparison}.
 * The public interface documents the exact preparation, validity, reset and fleet-short-circuit
 * contracts for rules implemented in any bundle. Argument positions imply no better/worse rank.
 * <p>
 * The legacy callback adapter retains direct access to the supplied lists, preserving its existing
 * callback behavior. Composed rules receive this object through the public interface, whose list
 * getters provide unmodifiable views. The constructor retains the supplied references without
 * copying; the object belongs to one comparison and is never a leaderboard-wide cache.
 */
class RankComparison implements LeaderboardRankComparison {
    /** First comparison argument; this position does not imply a better rank. */
    final Competitor o1;
    /** Second comparison argument; this position does not imply a worse rank. */
    final Competitor o2;
    /**
     * Decisive fleet comparison: a negative value means {@link #o1} ranks better than {@link #o2},
     * a positive value means {@code o1} ranks worse than {@code o2}, and zero means no authoritative
     * fleet decision was found. A non-zero value means
     * preparation stopped at the deciding race column. The score lists, sums and Medal-related
     * fields may therefore omit later selected columns; use this fleet result to decide the
     * comparison without consulting those potentially incomplete fields.
     */
    final int result;
    /** Retained provisional fleet result; used only after authoritative fleets and Medal stage do not decide. */
    final int defaultFleetBasedComparisonResult;
    /** Competitor 1's valid non-null cached net entries, including zeros and entries preceding resets. */
    final List<Pair<RaceColumn, Double>> o1Scores;
    /** Competitor 1's valid non-null cached total entries; discards and zero-factor columns are retained. */
    final List<Pair<RaceColumn, Double>> o1TotalPoints;
    /** Competitor 1's overall net sum with live carried points and deferred resets, as defined above. */
    final double o1ScoreSum;
    /** Competitor 1's non-null net entries from jointly valid non-carry Medal columns. */
    final List<Pair<RaceColumn, Double>> o1ScoringMedalRaces;
    /** Competitor 1's scoring-Medal net sum; starts at +0.0, excludes carries and never resets. */
    final Double o1MedalRaceScoreSum;
    /** Competitor 1's last jointly valid Medal carry-forward net value, possibly null; initially null. */
    final Double o1CarryForwardScoreInMedals;
    /** Competitor 2 counterpart of {@link #o1Scores}, selected using competitor 2's own validity and net values. */
    final List<Pair<RaceColumn, Double>> o2Scores;
    /** Competitor 2 counterpart of {@link #o1TotalPoints}, with its own independently retained columns. */
    final List<Pair<RaceColumn, Double>> o2TotalPoints;
    /** Competitor 2 counterpart of {@link #o1ScoreSum}, with its own carried points and reset state. */
    final double o2ScoreSum;
    /** Competitor 2 counterpart of {@link #o1ScoringMedalRaces}; the two lists need not have equal lengths. */
    final List<Pair<RaceColumn, Double>> o2ScoringMedalRaces;
    /** Competitor 2 counterpart of {@link #o1MedalRaceScoreSum}. */
    final Double o2MedalRaceScoreSum;
    /** Competitor 2 counterpart of {@link #o1CarryForwardScoreInMedals}. */
    final Double o2CarryForwardScoreInMedals;
    /** Competitor 1's count from the legacy Medal-win update sequence; zero for the ordinary presets. */
    final int numberOfMedalRacesWonO1;
    /** Competitor 2 counterpart of {@link #numberOfMedalRacesWonO1}. */
    final int numberOfMedalRacesWonO2;
    /** Competitor 1's last qualifying Medal-Series index, or -1; see {@link DefaultLeaderboardRankingRules#LATEST_MEDAL_STAGE}. */
    final int zeroBasedIndexOfLastMedalSeriesInWhichO1Scored;
    /** Competitor 2 counterpart of {@link #zeroBasedIndexOfLastMedalSeriesInWhichO1Scored}. */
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

    @Override
    public Competitor getO1() {
        return o1;
    }

    @Override
    public Competitor getO2() {
        return o2;
    }

    @Override
    public int getAuthoritativeFleetResult() {
        return result;
    }

    @Override
    public int getProvisionalFleetResult() {
        return defaultFleetBasedComparisonResult;
    }

    @Override
    public List<Pair<RaceColumn, Double>> getO1Scores() {
        return Collections.unmodifiableList(o1Scores);
    }

    @Override
    public List<Pair<RaceColumn, Double>> getO1TotalPoints() {
        return Collections.unmodifiableList(o1TotalPoints);
    }

    @Override
    public double getO1ScoreSum() {
        return o1ScoreSum;
    }

    @Override
    public List<Pair<RaceColumn, Double>> getO1ScoringMedalRaces() {
        return Collections.unmodifiableList(o1ScoringMedalRaces);
    }

    @Override
    public Double getO1MedalRaceScoreSum() {
        return o1MedalRaceScoreSum;
    }

    @Override
    public Double getO1CarryForwardScoreInMedals() {
        return o1CarryForwardScoreInMedals;
    }

    @Override
    public List<Pair<RaceColumn, Double>> getO2Scores() {
        return Collections.unmodifiableList(o2Scores);
    }

    @Override
    public List<Pair<RaceColumn, Double>> getO2TotalPoints() {
        return Collections.unmodifiableList(o2TotalPoints);
    }

    @Override
    public double getO2ScoreSum() {
        return o2ScoreSum;
    }

    @Override
    public List<Pair<RaceColumn, Double>> getO2ScoringMedalRaces() {
        return Collections.unmodifiableList(o2ScoringMedalRaces);
    }

    @Override
    public Double getO2MedalRaceScoreSum() {
        return o2MedalRaceScoreSum;
    }

    @Override
    public Double getO2CarryForwardScoreInMedals() {
        return o2CarryForwardScoreInMedals;
    }

    @Override
    public int getNumberOfMedalRacesWonO1() {
        return numberOfMedalRacesWonO1;
    }

    @Override
    public int getNumberOfMedalRacesWonO2() {
        return numberOfMedalRacesWonO2;
    }

    @Override
    public int getZeroBasedIndexOfLastMedalSeriesInWhichO1Scored() {
        return zeroBasedIndexOfLastMedalSeriesInWhichO1Scored;
    }

    @Override
    public int getZeroBasedIndexOfLastMedalSeriesInWhichO2Scored() {
        return zeroBasedIndexOfLastMedalSeriesInWhichO2Scored;
    }
}
