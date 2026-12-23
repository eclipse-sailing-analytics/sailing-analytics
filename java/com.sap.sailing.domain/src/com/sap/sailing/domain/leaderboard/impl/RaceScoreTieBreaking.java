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
import com.sap.sse.common.Util;
import com.sap.sse.common.Util.Pair;

/**
 * Score-vector operations shared by composed ranking rules and legacy {@link ScoringScheme}
 * callbacks. These methods return negative for competitor 1, positive for competitor 2, and zero
 * when they do not decide. They do not check an overall-score tie, choose a race scope, calculate
 * discards, or establish shared sporting ranks; the caller owns those preconditions and decisions.
 * All input sequences and entries, their columns, the scheme and required comparators must be non-null.
 * Entry values may be null. Input sequences and discard sets are not modified.
 * <p>
 * Both operations compare entries by sequence position, not by matching column identities. They
 * also preserve an historical <em>remaining-entry override</em>: after paired traversal stops,
 * having entries left when the other iterator has none takes precedence even over a non-zero
 * score comparison just obtained. The exact procedure is documented on each method. This detail
 * must not be replaced with an ordinary lexicographic comparison or summarized as "longer wins
 * only if all compared scores tie". Changing it is a separate behavior decision.
 * <p>
 * Numerical order, null handling and tolerance come from
 * {@link ScoringScheme#getScoreComparator(boolean)}. The concrete ordinary-preset contract is
 * specified by {@link DefaultLeaderboardRankingRules}; compatibility callers may supply other schemes and
 * other best-score sorting comparators. These are implementation contracts for the existing A8-style
 * operations, not a claim that every supplied scope or specialization implements an event's rules.
 */
class RaceScoreTieBreaking {
    /**
     * Builds and compares weighted best-to-worst score vectors for the caller-selected scope.
     * For each competitor separately, construct a new vector in this exact order:
     * <ol>
     * <li>Visit the supplied entries in their existing order. Exclude an entry when
     * {@link ScoringScheme#getScoreFactor(RaceColumn)} returns exactly zero, including negative
     * zero. This check applies even if the value is null, and irrespective of discard inclusion.</li>
     * <li>Unless {@code includeDiscardedResults} is true, also exclude entries whose column is in
     * that competitor's supplied discard set. No new discards are selected for the input scope.</li>
     * <li>For each retained entry, preserve its column and map its value {@code t} to null if
     * {@code t == null}, otherwise to {@link ScoringScheme#getScoreScaledByFactor(RaceColumn, double)}
     * applied once to {@code t}. Thus the caller must supply unweighted total points, not already
     * weighted net points. The scheme's scaling contract need not be simple multiplication.</li>
     * <li>Sort the new vector with {@link Collections#sort(List, Comparator)} using
     * {@code ruleA8_1ScoreComparator}. This sort is stable for entries that compare equal. The sort
     * comparator sees the column and scaled value and may impose a scope-specific priority, such
     * as Finals before Qualification. No column-matching pass follows the sort.</li>
     * </ol>
     * Let {@code A} and {@code B} be the sorted vectors, with lengths {@code m} and {@code n},
     * and let {@code C} be the scheme's score comparator with {@code nullScoresAreBetter}.
     * Compare them as follows:
     * <pre>
     * k = 0; result = 0;
     * while (result == 0 and k &lt; m and k &lt; n) {
     *     result = C(A[k].value, B[k].value);
     *     k = k + 1;
     * }
     * if ((k &lt; m) != (k &lt; n)) {
     *     result = (k &lt; m) ? -1 : +1;
     * }
     * return result;
     * </pre>
     * The value comparison uses {@code C}, not {@code ruleA8_1ScoreComparator}; column-specific
     * sorting priorities order each vector but do not themselves decide a paired value comparison.
     * Two empty vectors return zero; a non-empty vector beats an empty one. A null entry is still
     * an entry for exhaustion purposes. If a difference is found while both vectors still have
     * entries left, that difference is returned even when their original lengths differ. If exactly
     * one vector has entries left, the override wins instead.
     * <p>
     * Examples with ascending finite-score comparison, factor 1 and no discards:
     * [1, 5] versus [2, 4] returns -1 at the first entries; [2, 3] versus [1] also returns -1,
     * because the first vector has an entry left after the initial +1 comparison. In contrast,
     * [3, 4, 5] versus [1, 2] returns +1: both vectors still have entries after the first comparison.
     * These examples specify the preserved algorithm, including its non-lexicographic edge case.
     *
     * @param o1Scores unweighted total-point entries for competitor 1 in the caller-selected scope
     * @param o1Discards competitor 1's authoritative discarded columns; required when discards are excluded
     * @param o2Scores unweighted total-point entries for competitor 2 in the caller-selected scope
     * @param o2Discards competitor 2's authoritative discarded columns; required when discards are excluded
     * @param includeDiscardedResults whether discard membership is ignored; zero-factor exclusion still applies
     * @param ruleA8_1ScoreComparator comparator used only to sort each weighted vector
     * @param scoringScheme provider of factors, scaling and paired value comparison
     * @param nullScoresAreBetter passed unchanged to the scheme's paired score comparator
     * @return the signed decision from the procedure above, including the remaining-entry override
     */
    static int compareByBestScores(final Iterable<Pair<RaceColumn, Double>> o1Scores,
            final Set<RaceColumn> o1Discards, final Iterable<Pair<RaceColumn, Double>> o2Scores,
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
            // Exactly one iterator has entries left: prefer it even if the last score comparison was non-zero.
            result = o1Iter.hasNext() ? -1 : 1;
        }
        return result;
    }

    private static List<Pair<RaceColumn, Double>> getWeightedScoresForBetterScoreTieBreak(
            final Iterable<Pair<RaceColumn, Double>> scores, final Set<RaceColumn> discards,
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

    /**
     * Compares the caller's total-point sequences from last to first, including discarded results.
     * The method itself does not select or exclude entries: it neither scales points nor filters
     * factors, discards, carries, invalid scores or null values. Callers supply the exact sequences
     * to be considered. In composed ordinary ranking, preparation has already omitted each
     * competitor's invalid and null totals, while retaining discarded and factor-zero totals.
     * {@link Util#listIteratorAtEnd(Iterable)} traverses prepared backing lists directly; another finite
     * iterable is copied once in iteration order to support backward traversal.
     * <p>
     * Let {@code A} and {@code B} be the supplied sequences, with lengths {@code m} and {@code n},
     * and obtain {@code C = scoringScheme.getScoreComparator(nullScoresAreBetter)} once. Execute:
     * <pre>
     * k = 0; result = 0;
     * while (result == 0 and k &lt; m and k &lt; n) {
     *     result = C(A[m - 1 - k].value, B[n - 1 - k].value);
     *     k = k + 1;
     * }
     * if ((k &lt; m) != (k &lt; n)) {
     *     result = (k &lt; m) ? -1 : +1;
     * }
     * return result;
     * </pre>
     * Column identities and times are never compared, so the paired last retained entries may
     * represent different races. A null explicitly supplied by a compatibility caller is passed
     * to {@code C}, not skipped. Two empty sequences return zero; a non-empty sequence beats an
     * empty one. The final remaining-entry override applies after a score difference as well as
     * after ties, exactly as in {@link #compareByBestScores}.
     * <p>
     * For example, chronological values [1, 4] versus [2] return -1 under ascending comparison:
     * 4 initially loses to 2, but the first iterator alone still has an entry. For [1, 4] versus
     * [3, 2], the same last-score difference returns +1 because both iterators have an entry left.
     *
     * @param o1ScoresIncludingDiscarded competitor 1's unweighted totals in selected-column order
     * @param o2ScoresIncludingDiscarded competitor 2's unweighted totals in selected-column order
     * @param scoringScheme provider of paired value comparison; no factor/scaling method is called here
     * @param nullScoresAreBetter passed unchanged to the scheme's score comparator
     * @return the signed decision from the reverse traversal and remaining-entry override above
     */
    static int compareByLastRace(final Iterable<Pair<RaceColumn, Double>> o1ScoresIncludingDiscarded,
            final Iterable<Pair<RaceColumn, Double>> o2ScoresIncludingDiscarded,
            final ScoringScheme scoringScheme, final boolean nullScoresAreBetter) {
        int result = 0;
        final Comparator<Double> pureScoreComparator = scoringScheme.getScoreComparator(nullScoresAreBetter);
        final ListIterator<Pair<RaceColumn, Double>> o1Iter = Util.listIteratorAtEnd(o1ScoresIncludingDiscarded);
        final ListIterator<Pair<RaceColumn, Double>> o2Iter = Util.listIteratorAtEnd(o2ScoresIncludingDiscarded);
        while (result == 0 && o1Iter.hasPrevious() && o2Iter.hasPrevious()) {
            result = pureScoreComparator.compare(o1Iter.previous().getB(), o2Iter.previous().getB());
        }
        if (o1Iter.hasPrevious() != o2Iter.hasPrevious()) {
            // Exactly one iterator has entries left: prefer it even if the last score comparison was non-zero.
            result = o1Iter.hasPrevious() ? -1 : 1;
        }
        return result;
    }
}
