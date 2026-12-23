package com.sap.sailing.domain.leaderboard.impl;

import java.util.Collections;
import java.util.List;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.leaderboard.LeaderboardRankComparison;
import com.sap.sse.common.Util.Pair;

/**
 * Internal storage for the {@link Competitor} pair-specific evidence specified by {@link LeaderboardRankComparison}.
 * The public interface documents the exact preparation, validity, reset and fleet-short-circuit contracts for rules
 * implemented in any bundle. Argument positions imply no better/worse rank.
 * <p>
 * Both calculation paths consume this object through the public interface. The {@code readOnlyScoreLists} constructor
 * argument selects the list-access contract: composed rules receive unmodifiable views, whereas the legacy callback
 * adapter receives the supplied mutable lists so that mutations by one callback remain visible to later callbacks.
 * For example, the legacy score-sum and last-Medal callbacks receive the same net-score lists. List access does not
 * copy their contents; the object belongs to one comparison and is never a leaderboard-wide cache.
 * <p>
 * When {@link #getPreemptiveFleetComparisonResult()} is non-zero, only that result and the two competitor identities
 * may be read. All other getters assert that preparation completed without a preemptive fleet decision. This catches
 * accidental use of partial score evidence when assertions are enabled, independently of the list-access mode.
 * The same access restriction applies when the deciding column happens to be the last selected column, even though
 * the evidence is complete in that case: the preemptive result alone must decide the comparison.
 */
class LeaderboardRankComparisonImpl implements LeaderboardRankComparison {
    private final boolean readOnlyScoreLists;
    /** First comparison argument; this position does not imply a better rank. */
    private final Competitor o1;
    /** Second comparison argument; this position does not imply a worse rank. */
    private final Competitor o2;
    /**
     * Preemptive fleet comparison, taking precedence over every subsequent ranking rule:
     * a negative value means {@link #o1} ranks better than {@link #o2},
     * a positive value means {@code o1} ranks worse than {@code o2}, and zero means no authoritative
     * fleet decision was found. A non-zero value means
     * preparation stopped at the deciding race column. The score lists, sums and Medal-related
     * fields may therefore omit later selected columns; use this fleet result to decide the
     * comparison without consulting those potentially incomplete fields.
     */
    private final int preemptiveFleetComparisonResult;
    /** Retained provisional fleet result; used only after authoritative fleets and Medal stage do not decide. */
    private final int defaultFleetBasedComparisonResult;
    /** Competitor 1's valid non-null cached net entries, including zeros and entries preceding resets. */
    private final List<Pair<RaceColumn, Double>> o1Scores;
    /** Competitor 1's valid non-null cached total entries; discards and zero-factor columns are retained. */
    private final List<Pair<RaceColumn, Double>> o1TotalPoints;
    /** Competitor 1's overall net sum with live carried points and deferred resets, as defined above. */
    private final double o1ScoreSum;
    /** Competitor 1's non-null net entries from jointly valid non-carry Medal columns. */
    private final List<Pair<RaceColumn, Double>> o1ScoringMedalRaces;
    /** Competitor 1's scoring-Medal net sum; starts at +0.0, excludes carries and never resets. */
    private final Double o1MedalRaceScoreSum;
    /** Competitor 1's last jointly valid Medal carry-forward net value, possibly null; initially null. */
    private final Double o1CarryForwardScoreInMedals;
    /** Competitor 2 counterpart of {@link #o1Scores}, selected using competitor 2's own validity and net values. */
    private final List<Pair<RaceColumn, Double>> o2Scores;
    /** Competitor 2 counterpart of {@link #o1TotalPoints}, with its own independently retained columns. */
    private final List<Pair<RaceColumn, Double>> o2TotalPoints;
    /** Competitor 2 counterpart of {@link #o1ScoreSum}, with its own carried points and reset state. */
    private final double o2ScoreSum;
    /** Competitor 2 counterpart of {@link #o1ScoringMedalRaces}; the two lists need not have equal lengths. */
    private final List<Pair<RaceColumn, Double>> o2ScoringMedalRaces;
    /** Competitor 2 counterpart of {@link #o1MedalRaceScoreSum}. */
    private final Double o2MedalRaceScoreSum;
    /** Competitor 2 counterpart of {@link #o1CarryForwardScoreInMedals}. */
    private final Double o2CarryForwardScoreInMedals;
    /** Competitor 1's count from the legacy Medal-win update sequence; zero for the ordinary presets. */
    private final int numberOfMedalRacesWonO1;
    /** Competitor 2 counterpart of {@link #numberOfMedalRacesWonO1}. */
    private final int numberOfMedalRacesWonO2;
    /** Competitor 1's last qualifying Medal-Series index, or -1; see {@link DefaultLeaderboardRankingRules#LATEST_MEDAL_STAGE}. */
    private final int zeroBasedIndexOfLastMedalSeriesInWhichO1Scored;
    /** Competitor 2 counterpart of {@link #zeroBasedIndexOfLastMedalSeriesInWhichO1Scored}. */
    private final int zeroBasedIndexOfLastMedalSeriesInWhichO2Scored;

    LeaderboardRankComparisonImpl(final Competitor o1,
            final Competitor o2,
            final int preemptiveFleetComparisonResult,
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
            final int zeroBasedIndexOfLastMedalSeriesInWhichO2Scored,
            final boolean readOnlyScoreLists) {
        this.readOnlyScoreLists = readOnlyScoreLists;
        this.o1 = o1;
        this.o2 = o2;
        this.preemptiveFleetComparisonResult = preemptiveFleetComparisonResult;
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
    public int getPreemptiveFleetComparisonResult() {
        return preemptiveFleetComparisonResult;
    }

    @Override
    public int getProvisionalFleetResult() {
        assert preemptiveFleetComparisonResult == 0 : "Preemptive fleet result must decide without other evidence";
        return defaultFleetBasedComparisonResult;
    }

    @Override
    public List<Pair<RaceColumn, Double>> getO1Scores() {
        assert preemptiveFleetComparisonResult == 0 : "Preemptive fleet result must decide without other evidence";
        return getScoreList(o1Scores);
    }

    @Override
    public List<Pair<RaceColumn, Double>> getO1TotalPoints() {
        assert preemptiveFleetComparisonResult == 0 : "Preemptive fleet result must decide without other evidence";
        return getScoreList(o1TotalPoints);
    }

    @Override
    public double getO1ScoreSum() {
        assert preemptiveFleetComparisonResult == 0 : "Preemptive fleet result must decide without other evidence";
        return o1ScoreSum;
    }

    @Override
    public List<Pair<RaceColumn, Double>> getO1ScoringMedalRaces() {
        assert preemptiveFleetComparisonResult == 0 : "Preemptive fleet result must decide without other evidence";
        return getScoreList(o1ScoringMedalRaces);
    }

    @Override
    public Double getO1MedalRaceScoreSum() {
        assert preemptiveFleetComparisonResult == 0 : "Preemptive fleet result must decide without other evidence";
        return o1MedalRaceScoreSum;
    }

    @Override
    public Double getO1CarryForwardScoreInMedals() {
        assert preemptiveFleetComparisonResult == 0 : "Preemptive fleet result must decide without other evidence";
        return o1CarryForwardScoreInMedals;
    }

    @Override
    public List<Pair<RaceColumn, Double>> getO2Scores() {
        assert preemptiveFleetComparisonResult == 0 : "Preemptive fleet result must decide without other evidence";
        return getScoreList(o2Scores);
    }

    @Override
    public List<Pair<RaceColumn, Double>> getO2TotalPoints() {
        assert preemptiveFleetComparisonResult == 0 : "Preemptive fleet result must decide without other evidence";
        return getScoreList(o2TotalPoints);
    }

    @Override
    public double getO2ScoreSum() {
        assert preemptiveFleetComparisonResult == 0 : "Preemptive fleet result must decide without other evidence";
        return o2ScoreSum;
    }

    @Override
    public List<Pair<RaceColumn, Double>> getO2ScoringMedalRaces() {
        assert preemptiveFleetComparisonResult == 0 : "Preemptive fleet result must decide without other evidence";
        return getScoreList(o2ScoringMedalRaces);
    }

    @Override
    public Double getO2MedalRaceScoreSum() {
        assert preemptiveFleetComparisonResult == 0 : "Preemptive fleet result must decide without other evidence";
        return o2MedalRaceScoreSum;
    }

    @Override
    public Double getO2CarryForwardScoreInMedals() {
        assert preemptiveFleetComparisonResult == 0 : "Preemptive fleet result must decide without other evidence";
        return o2CarryForwardScoreInMedals;
    }

    @Override
    public int getNumberOfMedalRacesWonO1() {
        assert preemptiveFleetComparisonResult == 0 : "Preemptive fleet result must decide without other evidence";
        return numberOfMedalRacesWonO1;
    }

    @Override
    public int getNumberOfMedalRacesWonO2() {
        assert preemptiveFleetComparisonResult == 0 : "Preemptive fleet result must decide without other evidence";
        return numberOfMedalRacesWonO2;
    }

    @Override
    public int getZeroBasedIndexOfLastMedalSeriesInWhichO1Scored() {
        assert preemptiveFleetComparisonResult == 0 : "Preemptive fleet result must decide without other evidence";
        return zeroBasedIndexOfLastMedalSeriesInWhichO1Scored;
    }

    @Override
    public int getZeroBasedIndexOfLastMedalSeriesInWhichO2Scored() {
        assert preemptiveFleetComparisonResult == 0 : "Preemptive fleet result must decide without other evidence";
        return zeroBasedIndexOfLastMedalSeriesInWhichO2Scored;
    }

    private List<Pair<RaceColumn, Double>> getScoreList(final List<Pair<RaceColumn, Double>> scores) {
        return readOnlyScoreLists ? Collections.unmodifiableList(scores) : scores;
    }
}
