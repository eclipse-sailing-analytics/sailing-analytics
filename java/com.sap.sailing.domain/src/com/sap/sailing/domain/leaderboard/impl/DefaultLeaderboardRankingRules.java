package com.sap.sailing.domain.leaderboard.impl;

import java.util.ArrayList;
import java.util.List;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.leaderboard.LeaderboardRankComparison;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingRule;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingRuleContext;
import com.sap.sse.common.Util;
import com.sap.sse.common.Util.Pair;

/**
 * Standard, stateless implementations of {@link LeaderboardRankingRule}, used by the ordinary {@link LowPoint} and
 * {@link LowPointA82Only} compositions. Each constant specifies one decision, including the exact input scope and the
 * cases in which it leaves the comparison undecided. Point assignment, penalties, corrections and discard selection are
 * upstream inputs; these rules do not choose new points or a new discard budget.
 *
 * <h2>Invocation and composition contract</h2> In every rule, competitor 1 and competitor 2 mean
 * {@link LeaderboardRankComparison#getO1()} and {@link LeaderboardRankComparison#getO2()}, respectively, without
 * implying their eventual rank. A negative return value means competitor 1 ranks better than competitor 2, a positive
 * value means competitor 1 ranks worse than competitor 2, and zero means this rule does not decide. Only the sign is
 * significant. Zero does not by itself establish a shared sporting rank or equality of competitors.
 * <p>
 * {@link ComposedLeaderboardTotalRankCalculation#comparePreparedScores(LeaderboardRankComparison)} evaluates the configured rules
 * in order, returning the first non-zero result without invoking later rules. The exact sequences are specified by
 * {@link LowPoint#getLeaderboardRankingPolicy} and {@link LowPointA82Only#getLeaderboardRankingPolicy}. In particular,
 * {@link #AUTHORITATIVE_FLEETS} must precede all other rules: a non-zero prepared fleet result can accompany incomplete
 * score evidence. Every other rule requires complete preparation and, in the supplied compositions, is reached only
 * after every preceding rule returned zero. Rules do not themselves recheck these sequencing preconditions. Exceptions
 * from input access, scheme callbacks or delegated comparisons propagate; no rule converts a failure into an undecided
 * result.
 *
 * <h2>Input terminology</h2> The context and {@link LeaderboardRankComparison} must belong to the same comparator
 * invocation. Lists and discard sets must be present for both competitors. The preparation contract in
 * {@link LeaderboardRankComparison} defines validity, total points, net points, selected-column order, score resets and
 * the distinction between captured and comparison-time inputs. In particular:
 * <ul>
 * <li><em>Total points</em> are the supplied, unweighted column points, already including whatever corrections or
 * penalties their provider applies. They are not necessarily raw finishing ranks.</li>
 * <li><em>Net points</em> are the leaderboard-provided column contributions after its scaling and discarding logic. A
 * non-null zero is a score; a null value is missing.</li>
 * <li>A column can be valid in a competitor's net score without that competitor having a non-null score. Medal evidence
 * requires validity for both competitors, but non-null scores are selected independently for each. The two retained
 * sequences need not contain the same columns.</li>
 * <li>Column order is the supplied leaderboard order, not a sort by start time, finish time or name. A scoring Medal
 * column has its Medal flag set and its carry-forward flag clear. Its membership in a Series is a separate condition,
 * required by {@link #LATEST_MEDAL_STAGE}.</li>
 * </ul>
 *
 * <h2>Numerical comparison and scaling</h2> In the specifications below, {@code C(a, b)} means
 * {@code calculation.getScoringScheme().getScoreComparator(calculation.isNullScoresAreBetter()).compare(a, b)}. For the
 * two concrete ordinary presets, its exact branches are:
 * <ol>
 * <li>Two nulls compare equal. A single null compares better when {@code nullScoresAreBetter} is true and worse
 * otherwise.</li>
 * <li>For two non-null values, return zero if the Java double expression {@code Math.abs(a - b) < 0.0000000001} is
 * true; otherwise return +1 if {@code a > b}, and -1 otherwise. The threshold is strict. No decimal rounding or integer
 * conversion is performed.</li>
 * </ol>
 * Sporting inputs and derived scores are expected to be finite; the implementation does not validate or normalize
 * NaN/infinity before applying those branches. Tolerance-based equality is not a transitive equivalence relation, so it
 * must not be used to infer equivalence classes of boats.
 * <p>
 * Where scaling is required, the ordinary scheme takes an explicit column factor if present, otherwise 2 for a Medal
 * column and 1 for another column. For factor {@code f} and total points {@code t}, the Java double expression is
 * {@code t * f - (oneAlwaysStaysOne ? f - 1 : 0)}. This follows the scheme's factor and scaling methods; it must not be
 * replaced with unconditional multiplication. Cached net points are not scaled again by these rules.
 *
 * <h2>Sporting interpretation and compatibility</h2> The A8 names refer to best-score and last-race tie-breaking from
 * the Racing Rules of Sailing. Their complete executable behavior is specified here, including retained historical
 * choices: positional matching of score sequences, the Medal applicability test on competitor 1 alone, and the
 * remaining-entry override described by {@link RaceScoreTieBreaking}. These details are part of the existing
 * implementation contract, not additional requirements attributed to World Sailing. Choosing or changing a composition
 * for an event requires checking its applicable racing rules and sailing instructions, including scopes and priority.
 * The final {@link #STABLE_DISPLAY_ORDER} is a presentation fallback, not a sporting tie-breaking rule or a definition
 * of shared ranks.
 */
public class DefaultLeaderboardRankingRules {
    /**
     * Returns {@link LeaderboardRankComparison#getPreemptiveFleetComparisonResult()}, the first non-zero authoritative fleet
     * comparison encountered during preparation, or zero when no such comparison was found.
     * <p>
     * A column is examined for fleet precedence only if it defines total order by fleet and is valid for both
     * competitors. For each competitor, preparation reuses the first known fleet within the column's Series; columns
     * without a Series share a separate null-Series cache entry. When none is known, it chooses the first fleet in the
     * column's fleet iteration for which the comparison leaderboard's {@code getAllCompetitors(column, fleet)} contains
     * that competitor. An unresolved assignment is retried at a later eligible column. This cache lives only for this
     * pair comparison and relies on the domain invariant that a competitor's fleet ordering is constant within a
     * Series.
     * <p>
     * If both fleets are known, their {@code fleet1.compareTo(fleet2)} result is authoritative. A non-zero value
     * terminates column preparation immediately and is returned unchanged here; smaller fleet ordering means better in
     * the standard fleet implementation. Zero clears any provisional fleet decision and allows preparation to continue.
     * If either fleet is unknown, this column cannot produce an authoritative result. No score, participation or
     * later-column decision may override a non-zero authoritative result. Example: known Gold versus known Silver is
     * decided by fleet ordering regardless of their accumulated points.
     */
    public static final LeaderboardRankingRule AUTHORITATIVE_FLEETS = new LeaderboardRankingRule() {
        @Override
        public int compare(final LeaderboardRankingRuleContext calculation, final LeaderboardRankComparison scores) {
            return scores.getPreemptiveFleetComparisonResult();
        }
    };
    
    /**
     * Prefers the competitor whose last qualifying Medal-column occurrence belongs to the later Series. Returns
     * {@code -Integer.compare(stage1, stage2)}, using
     * {@link LeaderboardRankComparison#getZeroBasedIndexOfLastMedalSeriesInWhichO1Scored()} and its competitor-2
     * counterpart. Thus a larger index wins; equal indices, including two -1 values, return zero.
     * <p>
     * Each index starts at -1. In selected-column order, it is overwritten by the zero-based position of a column's
     * Series in its regatta whenever the column is a Medal column in a Series, both competitors consider the column
     * valid, and the scheme regards this competitor as participating. For the ordinary presets, participation means a
     * non-null cached net score, including zero. A carry-forward Medal column can set the index even though it is
     * excluded from Medal subtotals. A flexible Medal column without a Series cannot set it. Missing scores do not
     * qualify.
     * <p>
     * This is the last qualifying occurrence in the supplied order, not a maximum over indices or a timestamp
     * comparison; normal leaderboard column order follows Series order. Index -1 loses to any non-negative index. For
     * example, indices 2 and 1 return -1, and indices -1 and 0 return +1.
     */
    public static final LeaderboardRankingRule LATEST_MEDAL_STAGE = new LeaderboardRankingRule() {
        @Override
        public int compare(final LeaderboardRankingRuleContext calculation, final LeaderboardRankComparison scores) {
            return -Integer.compare(scores.getZeroBasedIndexOfLastMedalSeriesInWhichO1Scored(),
                    scores.getZeroBasedIndexOfLastMedalSeriesInWhichO2Scored());
        }
    };
    
    /**
     * Returns {@link LeaderboardRankComparison#getProvisionalFleetResult()}, the retained fallback for incomplete fleet
     * membership, unchanged. It is considered only after authoritative fleets and Medal-stage precedence leave the
     * comparison undecided.
     * <p>
     * Preparation starts this value at zero and visits the same eligible columns as {@link #AUTHORITATIVE_FLEETS}. A
     * column with both fleet assignments known clears the value to zero, even when those fleets compare equal. For
     * other columns, a candidate fallback is stored only while the retained value is zero:
     * <ul>
     * <li>If neither assignment is known, the candidate is zero.</li>
     * <li>If only competitor 1's fleet {@code f} is known, the candidate is -1 if the column contains a different fleet
     * object {@code g} with {@code g.compareTo(f) != 0}, and zero otherwise.</li>
     * <li>If only competitor 2's fleet is known, the same condition yields +1 instead of -1.</li>
     * </ul>
     * Therefore the first non-zero fallback since the last authoritative equality is retained. Despite the historical
     * helper name {@code extremeFleetComparison}, this test does not require the known fleet to be the best or worst
     * fleet. It favors the known assignment even if it is the worse fleet: known Silver versus unknown yields -1 when a
     * differently ordered Gold fleet exists. A column containing only the known fleet, or only fleets comparing equal
     * to it, yields zero. This fallback behavior, rather than an inferred best/worst-fleet policy, is the compatibility
     * contract.
     */
    public static final LeaderboardRankingRule PROVISIONAL_FLEETS = new LeaderboardRankingRule() {
        @Override
        public int compare(final LeaderboardRankingRuleContext calculation, final LeaderboardRankComparison scores) {
            return scores.getProvisionalFleetResult();
        }
    };
    
    /**
     * Prefers having at least one valid, non-null net score to having none. For
     * {@code n1 = Util.size(scores.getO1Scores())} and {@code n2 = Util.size(scores.getO2Scores())}, returns
     * {@code Integer.signum(n2) - Integer.signum(n1)}: -1 for {@code n1 > 0, n2 == 0}, +1 for the reverse, and zero
     * when both are positive or both zero.
     * <p>
     * Counts include every retained net-score entry, including a discarded result represented by zero, a zero
     * contribution, carry-forward columns and entries preceding a later score reset. Missing or invalid scores
     * contribute no entry. This does not count physical starts, finishes, wins, or only races still contributing to the
     * final sum. In particular, counts 1 and 5 compare equal here, and the result is independent of
     * {@code nullScoresAreBetter}.
     */
    public static final LeaderboardRankingRule PARTICIPATION = new LeaderboardRankingRule() {
        @Override
        public int compare(final LeaderboardRankingRuleContext calculation, final LeaderboardRankComparison scores) {
            return compareParticipation(Util.size(scores.getO1Scores()), Util.size(scores.getO2Scores()));
        }
    };
    
    /**
     * Compares the prepared overall <em>net</em> sums: returns
     * {@code C(scores.getO1ScoreSum(), scores.getO2ScoreSum())}. The constant's name does not mean summing the
     * unweighted total-points lists. Zero means equality under the numerical comparator above.
     * <p>
     * For each competitor separately, preparation starts the sum with the carried points read through the
     * comparison-time leaderboard accessor. Before processing each selected column, it remembers whether a
     * starts-with-zero-score column has been encountered. At the next column with a valid, non-null cached net score,
     * it resets the sum to +0.0 if that flag is set, clears the flag and adds the score. Otherwise it adds the score
     * without a reset. An invalid or missing score leaves the sum unchanged and a pending reset pending. A non-null
     * zero does trigger a pending reset. Additions use Java double arithmetic in selected-column order.
     * <p>
     * All column kinds, including Medal and carry-forward columns, can contribute. Discards and factors are already
     * reflected in cached net points. A reset changes this sum but does not truncate the score lists used by
     * participation or A8 tie-breaking. For example, a carried score of 7 followed only by missing scores in a
     * resetting Series stays 7; its first valid net score of 3 resets the sum to 3. No additional carried-point,
     * discard or factor adjustment is performed by this rule itself.
     */
    public static final LeaderboardRankingRule TOTAL_POINTS = new LeaderboardRankingRule() {
        @Override
        public int compare(final LeaderboardRankingRuleContext calculation, final LeaderboardRankComparison scores) {
            return calculation.getScoringScheme().getScoreComparator(calculation.isNullScoresAreBetter())
                    .compare(scores.getO1ScoreSum(), scores.getO2ScoreSum());
        }
    };
    
    /**
     * Returns {@code C(scores.getO1MedalRaceScoreSum(), scores.getO2MedalRaceScoreSum())}. Each sum starts at +0.0 and
     * adds, in selected-column order, this competitor's non-null cached net scores from Medal columns that are not
     * carry-forward columns and are valid for <em>both</em> competitors. This joint validity condition makes the scope
     * pair-dependent in the general preparation path. Validity is always true for an ordinary LowPoint comparison
     * leaderboard.
     * <p>
     * These sums include all such Medal columns, not just the latest Medal Series. They neither start with leaderboard
     * carried points nor reset at starts-with-zero-score boundaries. Column factors and any net-score treatment have
     * already been applied. Missing scores are skipped independently for each competitor; no retained score means
     * numeric zero, not null. Flexible Medal columns can contribute even though they cannot establish a Series index
     * for {@link #LATEST_MEDAL_STAGE}. For example, retained net Medal scores [2, 4] and [3, 3] leave this rule
     * undecided at 6 versus 6. It is reached after overall sums tie; it does not give Medal points priority over
     * unequal totals.
     */
    public static final LeaderboardRankingRule MEDAL_POINTS = new LeaderboardRankingRule() {
        @Override
        public int compare(final LeaderboardRankingRuleContext calculation, final LeaderboardRankComparison scores) {
            return calculation.getScoringScheme().getScoreComparator(calculation.isNullScoresAreBetter())
                    .compare(scores.getO1MedalRaceScoreSum(), scores.getO2MedalRaceScoreSum());
        }
    };
    
    /**
     * Applies the best-score procedure specified by {@link RaceScoreTieBreaking#compareByBestScores} to the prepared
     * scoring-Medal scope, with discards excluded. Present only in the ordinary {@link LowPoint} composition, after
     * {@link #MEDAL_POINTS} returns zero.
     * <p>
     * Applicability is exactly {@code Util.size(scores.getO1ScoringMedalRaces()) > 1}. If false, return zero without
     * constructing tie vectors. This counts retained non-null net scores before filtering discards or factor-zero
     * columns, tests only competitor 1, and imposes no count condition on competitor 2. Reversing arguments can
     * therefore change applicability. This is a retained historical asymmetry, not a symmetric "both sailed multiple
     * Medal races" test.
     * <p>
     * When applicable, take each competitor's scoring-Medal list in its existing order (the scope defined for
     * {@link #MEDAL_POINTS}). For each listed column, retrieve that competitor's cached <em>unweighted total
     * points</em>; never scale its already weighted net score a second time. That lookup can be null even if the net
     * entry exists. Apply the competitor's existing discard set, exclude exactly zero-factor columns, scale remaining
     * non-null totals once, and sort by {@code C} from best to worst. Compare the resulting vectors using the shared
     * procedure, including its remaining-entry override. Both post-filter vectors may be empty, yielding zero.
     * <p>
     * There is no Medal-specific recalculation of discards, no restriction to the latest Medal Series, and no exclusion
     * of pre-reset Medal entries. With factor 1 and no discards, vectors [1, 5] and [2, 4] both total 6 but this rule
     * prefers the first competitor. Removing this rule alone does not disable overall A8.1; {@link LowPointA82Only}
     * omits both best-score rules.
     */
    public static final LeaderboardRankingRule MEDAL_BEST_SCORES = new LeaderboardRankingRule() {
        @Override
        public int compare(final LeaderboardRankingRuleContext calculation, final LeaderboardRankComparison scores) {
            return compareByBestScores(calculation, scores, /* scoringMedalRaces */ true);
        }
    };
    
    /**
     * Applies the best-score procedure specified by {@link RaceScoreTieBreaking#compareByBestScores} to
     * {@link LeaderboardRankComparison#getO1TotalPoints()} and {@link LeaderboardRankComparison#getO2TotalPoints()},
     * with discards excluded. Present only in the ordinary {@link LowPoint} composition, after the Medal rules leave
     * the comparison undecided. There is no additional minimum-count condition.
     * <p>
     * Each input contains this competitor's valid, non-null, unweighted total points across all selected columns,
     * including Medal and carry-forward columns and entries preceding a score reset. Opponent validity does not filter
     * this overall scope. Remove columns in this competitor's existing discard set and columns whose score factor is
     * exactly zero; scale each remaining score once and sort by {@code C} from best to worst. Compare by the shared
     * procedure, including its remaining-entry override; two empty vectors return zero. Scope selection does not choose
     * new discards or apply another subtotal/reset. The rule reads total points, not zeroed discarded net scores. For
     * factor 1 and no discards, [1, 4] beats [2, 3] despite equal overall sums.
     */
    public static final LeaderboardRankingRule OVERALL_BEST_SCORES = new LeaderboardRankingRule() {
        @Override
        public int compare(final LeaderboardRankingRuleContext calculation, final LeaderboardRankComparison scores) {
            return compareByBestScores(calculation, scores, /* scoringMedalRaces */ false);
        }
    };
    
    /**
     * Applies {@link RaceScoreTieBreaking#compareByLastRace} to each competitor's overall total-points list, returning
     * its result unchanged. This is the A8.2-style decision after the preceding applicable rules return zero; it occurs
     * in both ordinary compositions.
     * <p>
     * Walk each competitor's retained sequence independently from last to first, compare their next values with
     * {@code C}, and stop on a non-zero comparison or exhaustion of either sequence. Apply the shared remaining-entry
     * override afterward, even if a score difference was found. Column identities are not matched. Since preparation
     * omits missing/invalid totals, the paired entries can belong to different columns. "Last" means last in the
     * supplied sequence, not latest by timestamp and not necessarily the same race for both competitors.
     * <p>
     * Values are unweighted total points: no scaling, discard filtering, zero-factor filtering, Medal-only restriction,
     * carry-forward exclusion or reset truncation is performed. Thus a factor-zero column with a non-null total can
     * decide this rule, and a discarded score is still used. Missing totals have no placeholder in these prepared
     * lists; {@code nullScoresAreBetter} does not reinsert them. Two empty lists return zero.
     * <p>
     * For example, first competitor's columns R1=1, R3=3 and second competitor's R1=3, R2=1 have equal sums. Their
     * first reverse comparison is R3=3 against R2=1, favoring the second competitor, regardless of the different column
     * identities. This positional behavior and the preserved treatment of zero factors must be considered explicitly
     * when selecting an event's tie policy.
     */
    public static final LeaderboardRankingRule LAST_RACE = new LeaderboardRankingRule() {
        @Override
        public int compare(final LeaderboardRankingRuleContext calculation, final LeaderboardRankComparison scores) {
            return RaceScoreTieBreaking.compareByLastRace(scores.getO1TotalPoints(), scores.getO2TotalPoints(),
                    calculation.getScoringScheme(), calculation.isNullScoresAreBetter());
        }
    };
    
    /**
     * Orders competitors for stable display after all sporting decisions in the composition return zero. Returns the
     * case-sensitive {@link com.sap.sse.common.util.NaturalComparator} comparison of their
     * {@link com.sap.sailing.domain.base.Competitor#getStableLastResortOrderingCriterion() stable ordering criteria}.
     * The default criterion is the competitor name; a competitor with a boat uses its sail identifier when non-null and
     * otherwise its name.
     * <p>
     * Precisely, the comparator treats null as the empty string and divides each string into maximal consecutive
     * digit/non-digit blocks using {@link Character#isDigit(char)}. Two digit blocks are parsed as signed-long-range
     * integer values and compared numerically; every other block pair is compared by {@link String#compareTo(String)}.
     * The first non-zero block comparison wins. If no block decides before either string is exhausted, return the
     * difference of the full string lengths. Thus "Boat2" precedes "Boat10", and "2" precedes "02" after their numeric
     * blocks compare equal. Digit blocks must be parseable by {@link Long#valueOf(String)}; parsing failure propagates
     * rather than switching to another ordering. No case folding is performed.
     * <p>
     * Criteria that compare equal produce zero; there is no additional competitor-ID fallback. A non-zero result here
     * is solely a display-order decision. It must not be interpreted as a sporting result that independently resolves
     * an otherwise shared placing or awards a medal.
     */
    public static final LeaderboardRankingRule STABLE_DISPLAY_ORDER = new LeaderboardRankingRule() {
        @Override
        public int compare(final LeaderboardRankingRuleContext calculation, final LeaderboardRankComparison scores) {
            return calculation.compareByStableDisplayOrder(scores.getO1(), scores.getO2());
        }
    };

    private DefaultLeaderboardRankingRules() {
    }

    /**
     * Implements {@link #PARTICIPATION} for non-negative counts of retained net-score entries.
     *
     * @param numberOfScores1
     *            number of entries for o1; must be non-negative
     * @param numberOfScores2
     *            number of entries for o2; must be non-negative
     * @return negative if only o1 has scores, positive if only o2 has scores, otherwise zero
     */
    static int compareParticipation(final int numberOfScores1, final int numberOfScores2) {
        return Integer.signum(numberOfScores2) - Integer.signum(numberOfScores1);
    }

    /**
     * Selects the exact scope and applicability defined by {@link #MEDAL_BEST_SCORES} and {@link #OVERALL_BEST_SCORES}.
     * Existing discard decisions are passed through unchanged.
     */
    private static int compareByBestScores(final LeaderboardRankingRuleContext calculation,
            final LeaderboardRankComparison comparison, final boolean scoringMedalRaces) {
        final int result;
        // Preserve the legacy Medal applicability test on the first comparison argument only.
        if (!scoringMedalRaces || Util.size(comparison.getO1ScoringMedalRaces()) > 1) {
            final Iterable<Pair<RaceColumn, Double>> scores1;
            final Iterable<Pair<RaceColumn, Double>> scores2;
            if (scoringMedalRaces) {
                scores1 = getUnweightedScores(calculation, comparison.getO1(), comparison.getO1ScoringMedalRaces());
                scores2 = getUnweightedScores(calculation, comparison.getO2(), comparison.getO2ScoringMedalRaces());
            } else {
                scores1 = comparison.getO1TotalPoints();
                scores2 = comparison.getO2TotalPoints();
            }
            result = RaceScoreTieBreaking.compareByBestScores(scores1,
                    calculation.getDiscardedRaceColumns(comparison.getO1()), scores2,
                    calculation.getDiscardedRaceColumns(comparison.getO2()), /* includeDiscardedResults */ false,
                    (final Pair<RaceColumn, Double> score1, final Pair<RaceColumn, Double> score2) -> calculation
                            .getScoringScheme().getScoreComparator(calculation.isNullScoresAreBetter())
                            .compare(score1.getB(), score2.getB()),
                    calculation.getScoringScheme(), calculation.isNullScoresAreBetter());
        } else {
            result = 0;
        }
        return result;
    }

    /**
     * Retains a prepared net list's columns/order and retrieves each cached unweighted total, including null values. It
     * never attempts to reverse scaling arithmetically.
     */
    private static Iterable<Pair<RaceColumn, Double>> getUnweightedScores(final LeaderboardRankingRuleContext calculation,
            final Competitor competitor, final Iterable<Pair<RaceColumn, Double>> weightedScores) {
        final List<Pair<RaceColumn, Double>> result = new ArrayList<>();
        for (final Pair<RaceColumn, Double> score : weightedScores) {
            result.add(new Pair<>(score.getA(), calculation.getTotalPoints(competitor, score.getA())));
        }
        return result;
    }
}
