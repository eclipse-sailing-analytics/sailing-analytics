package com.sap.sailing.domain.leaderboard;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.leaderboard.impl.DefaultLeaderboardRankingRules;
import com.sap.sse.common.Util.Pair;

/**
 * Prepared input for deciding the relative rank of two competitors in a single comparison.
 * {@link #getO1()} and {@link #getO2()} identify the first and second comparison arguments; their positions
 * do not imply which competitor ranks better. The leaderboard comparator prepares this evidence
 * for the {@link LeaderboardRankingRule} implementations in its scheme-supplied policy to evaluate.
 *
 * <h2>Sources and lifetime</h2>
 * All sequences below follow the calculation's selected race-column iteration order. For competitor
 * {@code i} and column {@code c}, let {@code T_i(c)} and {@code N_i(c)} denote the total and net
 * points cached when the comparator was constructed. Total points come from the caller's supplied
 * function and are unweighted; the captured leaderboard computes net points using those totals and
 * its own discard/scaling logic. Its discard rule selects each competitor's discard set over the
 * selected columns. No ranking rule recalculates that set for a narrower tie-breaking scope.
 * <p>
 * Let {@code V_i(c)} denote the comparison-time result of the virtual leaderboard's scoring scheme
 * checking whether this competitor's column is valid in the net score. Validity is independent of
 * whether either cached value is null. The captured leaderboard and virtual leaderboard can differ;
 * eager points are not recalculated when validity or carried points are read for a comparison.
 * This object therefore describes the values actually read, not an atomic snapshot of mutable
 * domain state. The exact providers and their roles are retained by
 * {@link LeaderboardRankingRuleContext}.
 *
 * <h2>Overall score evidence</h2>
 * For each visited column, independently for each competitor:
 * <ul>
 * <li>Append {@code (c, N_i(c))} to {@code o<i>Scores} exactly when {@code V_i(c)} is true and
 * {@code N_i(c)} is non-null. A zero net contribution, including a discarded score represented as
 * zero, is retained and counts as an entry.</li>
 * <li>Append {@code (c, T_i(c))} to {@code o<i>TotalPoints} exactly when {@code V_i(c)} is true and
 * {@code T_i(c)} is non-null. Discarded totals and zero-factor columns are not excluded here.</li>
 * </ul>
 * Neither sequence contains null-valued entries. Their membership can nevertheless differ: a
 * leaderboard can supply a non-null net value with no total value. Entries are not aligned with
 * the opponent's sequence, and a score reset does not remove entries from either list.
 * <p>
 * Each {@code o<i>ScoreSum} starts with that competitor's carried points read through the virtual
 * leaderboard. Before testing validity at each column, preparation sets a pending-reset flag if
 * the column starts with zero score. When a valid non-null net score is next found, a pending reset
 * sets the sum to +0.0 and is cleared; then that net score is added. Missing or invalid scores leave
 * the sum and flag unchanged. Zero is non-null and can trigger the reset. All additions follow the
 * selected-column order using Java double arithmetic. This is the sum consumed by
 * {@link DefaultLeaderboardRankingRules#TOTAL_POINTS}; it need not equal the sum of the retained net list,
 * because of carried points and resets.
 *
 * <h2>Joint-validity Medal evidence</h2>
 * Medal-specific updates happen only for columns for which both {@code V_1(c)} and {@code V_2(c)}
 * are true and the column is marked as a Medal race. Within that joint scope:
 * <ul>
 * <li>For a non-carry-forward column, append each competitor's non-null net entry to its
 * {@code o<i>ScoringMedalRaces}, and add that value to its {@code o<i>MedalRaceScoreSum}. These sums
 * start at +0.0, skip missing values independently, and are never reset by starts-with-zero-score
 * columns. They exclude leaderboard carried points and carry-forward columns.</li>
 * <li>For a carry-forward column, overwrite each competitor's {@code o<i>CarryForwardScoreInMedals}
 * with its net value, including null. These fields start at null. An overwrite is not an addition.</li>
 * <li>For a column in a Series, ask the supplied scoring scheme whether each competitor participates
 * in this Medal column. When true, overwrite that competitor's last-Medal-Series index with this
 * Series' zero-based position in its regatta. Indices start at -1; no maximum is taken. Carry-forward
 * columns can set an index, but flexible columns without a Series cannot. The ordinary presets
 * regard a non-null net value, including zero, as participation.</li>
 * <li>If the supplied scheme enables Medal-win criteria, pass each competitor's previous win count
 * and pending-clear flag to the captured leaderboard scheme's Medal-win update callback, then
 * retain its returned count and flag for the next visited Medal column. Counts start at zero and
 * flags at false. The ordinary presets do not enable these callbacks; their counts stay zero.</li>
 * </ul>
 * Thus Medal-list membership, subtotals and stage evidence may depend on the opponent's validity,
 * even though each individual validity call has only one competitor argument. The scopes are not
 * restricted to the latest Medal Series and are not truncated by overall score resets.
 *
 * <h2>Fleet decisions and partial evidence</h2>
 * After score/Medal updates for a column, preparation evaluates fleet precedence if both competitors
 * consider it valid and it defines order by fleet. The exact membership-resolution, caching and
 * fallback procedures are specified by {@link DefaultLeaderboardRankingRules#AUTHORITATIVE_FLEETS} and
 * {@link DefaultLeaderboardRankingRules#PROVISIONAL_FLEETS}. The first authoritative non-zero result stops
 * column traversal immediately, after processing the deciding column. For example, if the selected
 * columns are R1 through R6 and fleet order decides at R2, the score lists, sums and Medal-related
 * fields have been updated for R1 and R2 only; R3 through R6 have not been processed for this pair.
 * The eagerly cached points can still exist for those later columns, but they have not been added
 * to this object's comparison evidence. The non-zero {@link #getPreemptiveFleetComparisonResult()} must therefore decide the
 * comparison without consulting those potentially incomplete fields. When it is zero, traversal
 * completed and the remaining rules may use the evidence prepared from all selected columns.
 * <p>
 * If {@link #getPreemptiveFleetComparisonResult()} is non-zero, only that getter, {@link #getO1()} and
 * {@link #getO2()} may be called. Every other getter requires a zero preemptive result, including the
 * provisional fleet result. The implementation checks this precondition with assertions, so invalid
 * access fails with {@link AssertionError} when assertions are enabled.
 * This is an access contract, not a test for actual incompleteness: if the deciding column is the last
 * selected column, preparation is complete, but its evidence must still remain unused after the
 * preemptive result has decided the comparison.
 * <p>
 * This view belongs to one comparison and must not be retained by a rule. Its score sequences support repeatable
 * iteration in selected race-column order. {@link LeaderboardRankingRule} implementations must not mutate the
 * sequences, their entries or the referenced live competitors and columns: later rules use the same evidence,
 * and changing a sequence would make it disagree with its already computed sum. This is a caller obligation,
 * not an enforced unmodifiable view; iterator mutation and downcasts must not be used to bypass it.
 * For reverse traversal, {@link com.sap.sse.common.Util#listIteratorAtEnd(Iterable)} obtains a cursor without
 * copying the prepared backing lists. The internal legacy adapter also consumes this interface, adapting only
 * at the historical {@link ScoringScheme} list-based callback boundaries. Mutations permitted by those callbacks
 * remain visible to later callbacks in that comparison; they do not affect another comparison's prepared sequences.
 */
public interface LeaderboardRankComparison {
    /** First comparison argument; this position does not imply a better rank. */
    Competitor getO1();

    /** Second comparison argument; this position does not imply a worse rank. */
    Competitor getO2();

    /**
     * Preemptive fleet comparison, taking precedence over every subsequent ranking rule:
     * a negative value means {@link #getO1()} ranks better than {@link #getO2()},
     * a positive value means {@code o1} ranks worse than {@code o2}, and zero means no authoritative
     * fleet decision was found. A non-zero value means
     * preparation stopped at the deciding race column. The score lists, sums and Medal-related
     * fields may therefore omit later selected columns; use this fleet result to decide the
     * comparison without consulting those potentially incomplete fields.
     */
    int getPreemptiveFleetComparisonResult();

    /** Retained provisional fleet result; used only after authoritative fleets and Medal stage do not decide. */
    int getProvisionalFleetResult();

    /** Competitor 1's valid non-null cached net entries, including zeros and entries preceding resets. */
    Iterable<Pair<RaceColumn, Double>> getO1Scores();

    /** Competitor 1's valid non-null cached total entries; discards and zero-factor columns are retained. */
    Iterable<Pair<RaceColumn, Double>> getO1TotalPoints();

    /** Competitor 1's overall net sum with live carried points and deferred resets, as defined above. */
    double getO1ScoreSum();

    /** Competitor 1's non-null net entries from jointly valid non-carry Medal columns. */
    Iterable<Pair<RaceColumn, Double>> getO1ScoringMedalRaces();

    /** Competitor 1's scoring-Medal net sum; starts at +0.0, excludes carries and never resets. */
    Double getO1MedalRaceScoreSum();

    /** Competitor 1's last jointly valid Medal carry-forward net value, possibly null; initially null. */
    Double getO1CarryForwardScoreInMedals();

    /** Competitor 2 counterpart of {@link #getO1Scores()}, selected using competitor 2's own validity and net values. */
    Iterable<Pair<RaceColumn, Double>> getO2Scores();

    /** Competitor 2 counterpart of {@link #getO1TotalPoints()}, with its own independently retained columns. */
    Iterable<Pair<RaceColumn, Double>> getO2TotalPoints();

    /** Competitor 2 counterpart of {@link #getO1ScoreSum()}, with its own carried points and reset state. */
    double getO2ScoreSum();

    /** Competitor 2 counterpart of {@link #getO1ScoringMedalRaces()}; the two lists need not have equal lengths. */
    Iterable<Pair<RaceColumn, Double>> getO2ScoringMedalRaces();

    /** Competitor 2 counterpart of {@link #getO1MedalRaceScoreSum()}. */
    Double getO2MedalRaceScoreSum();

    /** Competitor 2 counterpart of {@link #getO1CarryForwardScoreInMedals()}. */
    Double getO2CarryForwardScoreInMedals();

    /** Competitor 1's count from the legacy Medal-win update sequence; zero for the ordinary presets. */
    int getNumberOfMedalRacesWonO1();

    /** Competitor 2 counterpart of {@link #getNumberOfMedalRacesWonO1()}. */
    int getNumberOfMedalRacesWonO2();

    /** Competitor 1's last qualifying Medal-Series index, or -1; see {@link DefaultLeaderboardRankingRules#LATEST_MEDAL_STAGE}. */
    int getZeroBasedIndexOfLastMedalSeriesInWhichO1Scored();

    /** Competitor 2 counterpart of {@link #getZeroBasedIndexOfLastMedalSeriesInWhichO1Scored()}. */
    int getZeroBasedIndexOfLastMedalSeriesInWhichO2Scored();
}
