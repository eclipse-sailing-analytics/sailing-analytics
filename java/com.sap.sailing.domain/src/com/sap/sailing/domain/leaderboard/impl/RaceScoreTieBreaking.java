package com.sap.sailing.domain.leaderboard.impl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.ListIterator;
import java.util.Set;

import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.leaderboard.ScoringScheme;
import com.sap.sse.common.Util.Pair;

/**
 * Reusable pairwise Racing Rules of Sailing A8 tie comparisons. Callers choose the race scope before
 * invoking these operations; selecting a scope neither recalculates discards nor adds a subtotal rule.
 * {@link #compareByBestScores} consumes original, unweighted total points and the discard sets already
 * selected by the leaderboard. It applies the scoring scheme's factor/scaling contract exactly once
 * and omits factor-zero columns, even when their score is missing. The supplied sorting comparator
 * preserves specialized schemes' ordering of scores, for example Finals before Qualification.
 * <p>
 * {@link #compareByLastRace} traverses the supplied totals in reverse race order, including discards.
 * Its existing treatment of zero-factor races is intentionally preserved. Both operations retain the
 * historical remaining-list-length decision, which can override an earlier score difference when one
 * iterator alone has entries left; changing that behavior requires a separate sporting decision.
 * Score direction, numerical tolerance and scaling remain adapters to {@link ScoringScheme}.
 */
class RaceScoreTieBreaking {
    static int compareByBestScores(final List<Pair<RaceColumn, Double>> o1Scores,
            final Set<RaceColumn> o1Discards, final List<Pair<RaceColumn, Double>> o2Scores,
            final Set<RaceColumn> o2Discards, final boolean includeDiscardedResults,
            final Comparator<Pair<RaceColumn, Double>> ruleA8_1ScoreComparator,
            final ScoringScheme scoringScheme, final boolean nullScoresAreBetter) {
        final List<Pair<RaceColumn, Double>> o1NetScores = getWeightedScoresForBetterScoreTieBreak(o1Scores,
                o1Discards, includeDiscardedResults, scoringScheme);
        final List<Pair<RaceColumn, Double>> o2NetScores = getWeightedScoresForBetterScoreTieBreak(o2Scores,
                o2Discards, includeDiscardedResults, scoringScheme);
        Collections.sort(o1NetScores, ruleA8_1ScoreComparator);
        Collections.sort(o2NetScores, ruleA8_1ScoreComparator);
        // now both lists are sorted from best to worst score
        final Iterator<Pair<RaceColumn, Double>> o1Iter = o1NetScores.iterator();
        final Iterator<Pair<RaceColumn, Double>> o2Iter = o2NetScores.iterator();
        int result = 0;
        while (result == 0 && o1Iter.hasNext() && o2Iter.hasNext()) {
            result = scoringScheme.getScoreComparator(nullScoresAreBetter).compare(o1Iter.next().getB(), o2Iter.next().getB());
        }
        if (o1Iter.hasNext() != o2Iter.hasNext()) {
            // if, as may be allowed by some scoring scheme variants, competitors with different numbers of scored races are compared
            // and are equal for all races of the competitor who scored fewer races, the competitor who scored more races is preferred
            result = o1Iter.hasNext() ? -1 : 1;
        }
        return result;
    }

    private static List<Pair<RaceColumn, Double>> getWeightedScoresForBetterScoreTieBreak(
            final List<Pair<RaceColumn, Double>> scores, final Set<RaceColumn> discards,
            final boolean includeDiscardedResults, final ScoringScheme scoringScheme) {
        final List<Pair<RaceColumn, Double>> result = new ArrayList<>();
        for (final Pair<RaceColumn, Double> columnAndScore : scores) {
            final RaceColumn column = columnAndScore.getA();
            if (scoringScheme.getScoreFactor(column) != 0 && (includeDiscardedResults || !discards.contains(column))) {
                final Double score = columnAndScore.getB();
                result.add(new Pair<>(column, score == null ? null : scoringScheme.getScoreScaledByFactor(column, score)));
            }
        }
        return result;
    }

    static int compareByLastRace(final List<Pair<RaceColumn, Double>> o1ScoresIncludingDiscarded,
            final List<Pair<RaceColumn, Double>> o2ScoresIncludingDiscarded,
            final ScoringScheme scoringScheme, final boolean nullScoresAreBetter) {
        int result = 0;
        final Comparator<Double> pureScoreComparator = scoringScheme.getScoreComparator(nullScoresAreBetter);
        final ListIterator<Pair<RaceColumn, Double>> o1Iter = o1ScoresIncludingDiscarded.listIterator(o1ScoresIncludingDiscarded.size());
        final ListIterator<Pair<RaceColumn, Double>> o2Iter = o2ScoresIncludingDiscarded.listIterator(o2ScoresIncludingDiscarded.size());
        while (result == 0 && o1Iter.hasPrevious() && o2Iter.hasPrevious()) {
            result = pureScoreComparator.compare(o1Iter.previous().getB(), o2Iter.previous().getB());
        }
        if (o1Iter.hasPrevious() != o2Iter.hasPrevious()) {
            // if, as may be allowed by some scoring scheme variants, competitors with different numbers of scored races are compared
            // and are equal for all races of the competitor who scored fewer races, the competitor who scored more races is preferred
            result = o1Iter.hasPrevious() ? -1 : 1;
        }
        return result;
    }
}
