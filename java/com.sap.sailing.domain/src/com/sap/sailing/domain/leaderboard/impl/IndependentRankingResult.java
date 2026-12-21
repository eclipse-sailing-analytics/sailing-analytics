package com.sap.sailing.domain.leaderboard.impl;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingRule;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingPolicy;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingPolicyContext;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingRuleContext;

/**
 * Stores the sporting order of a supplied group of competitors for use by another stage's ranking rules.
 * For example, a Final may need the Qualification order to resolve a tie, while advancement from a
 * Quarterfinal to a Semifinal needs the Quarterfinal order. The source result must include everyone who
 * belongs to that source stage, not just the finalists or the two competitors currently being compared.
 * Otherwise, counting positions in the source result could produce different ranks.
 * <p>
 * The caller supplies a {@link Comparator} that decides the sporting order. During construction, this
 * class calls it for every ordered pair of different competitors: A against B, B against A, A against C,
 * and so on. It stores whether the first competitor ranks better, worse, or is still tied after applying
 * the supplied rules. Later calls to {@link #compare} read those stored answers without calling the source
 * comparator again. Construct a new result after relevant scores or rules change. The source comparator
 * must leave unresolved sporting ties equal; it must not break them using names, sail numbers or other
 * criteria used only to arrange competitors consistently on screen.
 *
 * <h2>Rank bounds and advancement</h2>
 * A sporting tie can leave several possible positions for a competitor. This class records two
 * one-based numbers instead of choosing an arbitrary position:
 * <ul>
 * <li>{@link #getBestRank}: one plus the number of opponents ranked strictly ahead of this competitor.</li>
 * <li>{@link #getWorstRank}: the best rank plus the number of other competitors still tied with this
 * competitor.</li>
 * </ul>
 * For example, suppose A ranks ahead of both B and C, B and C remain tied, and both rank ahead of D.
 * A has bounds 1–1, B and C each have bounds 2–3, and D has bounds 4–4. If only ranks 1–2 advance,
 * the B/C tie crosses the advancement boundary: neither B nor C is guaranteed a place in that range.
 * {@link StagePromotionConnection#promotes} therefore does not select either of them from this result.
 * Choosing B just because its name sorts before C would turn a display convention into a sporting
 * decision. If ranks 1–3 advance instead, both B and C are within the qualifying range.
 *
 * <h2>Requirements on comparisons</h2>
 * The rank-bound interpretation assumes consistent sporting comparisons. This class stores the supplied
 * answers; it does not repair contradictions or turn approximately equal scores into groups of tied
 * competitors. For example, a score comparison with a small numerical tolerance can consider A's score
 * equal to B's, and B's equal to C's, although A's and C's differ by more than that tolerance. The stored
 * comparison of A with C is still their direct comparison, not a tie inferred through B. With such
 * inconsistent comparisons, the two rank methods still return the counts defined above, but those
 * counts need not describe positions in any single consistent ordering of the whole group.
 *
 * <h2>Scoring policy and Qualification factories</h2>
 * The result representation does not depend on {@link LowPoint}: its constructor accepts the source
 * comparator, including a win-based stage order supplied by {@link EliminationStageRankingRule}.
 * The convenience method {@link #qualification(LeaderboardRankingRuleContext, List)} chooses the standard
 * low-point Qualification policy with both Appendix A8 tie-breaking steps. The overload
 * {@link #qualification(LeaderboardRankingRuleContext, List, LeaderboardRankingPolicy)} accepts an explicit policy instead;
 * for example, {@link QualificationTiePolicy#A82_ONLY} omits the best-score step in Qualification
 * independently of the Finals rules.
 * <p>
 * Both factories create a separate comparison calculation over the supplied Qualification columns,
 * using the calling context's scoring scheme rather than constructing a new {@code LowPoint} scheme.
 * The original leaderboard supplies all competitors, carried points, scoring factors and Series discard
 * settings. Discards are selected for the Qualification columns under those settings, rather than copied
 * from the combined Qualification/Finals calculation or pooled across separate Series. Race points are
 * reused from the calling context's captured scores. The separate calculation therefore retains the
 * Qualification result even when the Finals reset the overall points total.
 */
public class IndependentRankingResult implements Comparator<Competitor> {
    /**
     * Standard low-point Qualification tie procedures, independent of the Finals procedure.
     * Both retain authoritative fleets, participation and total points, and neither includes
     * display-name ordering. These are runtime policies, not persisted event settings; the
     * format selecting one must also provide the original Qualification population and columns.
     */
    public enum QualificationTiePolicy {
        A8, A82_ONLY;

        public LeaderboardRankingPolicy getRankingPolicy() {
            final List<LeaderboardRankingRule> rules = new ArrayList<>(Arrays.asList(
                    DefaultLeaderboardRankingRules.AUTHORITATIVE_FLEETS,
                    DefaultLeaderboardRankingRules.PROVISIONAL_FLEETS,
                    DefaultLeaderboardRankingRules.PARTICIPATION,
                    DefaultLeaderboardRankingRules.TOTAL_POINTS));
            if (this == A8) {
                rules.add(DefaultLeaderboardRankingRules.OVERALL_BEST_SCORES);
            }
            rules.add(DefaultLeaderboardRankingRules.LAST_RACE);
            return new LeaderboardRankingPolicy(rules);
        }
    }

    private final Map<Competitor, Integer> indices;
    private final int[][] decisions;
    private final int[] bestRanks;
    private final int[] worstRanks;

    /**
     * Evaluates and stores all competitor comparisons before returning the completed result.
     * The comparator is not retained; subsequent result queries use only the stored answers.
     *
     * @param population
     *            every competitor belonging to the source result, each occurring exactly once
     * @param comparator
     *            sporting order for that population: negative means the first competitor ranks better,
     *            positive means worse, and zero means the sporting rules do not separate them; inputs
     *            must remain stable during construction, and display-only tie-breaking must be omitted
     */
    public IndependentRankingResult(final Iterable<Competitor> population, final Comparator<Competitor> comparator) {
        final List<Competitor> entries = new ArrayList<>();
        population.forEach(entries::add);
        final Map<Competitor, Integer> mutableIndices = new HashMap<>();
        decisions = new int[entries.size()][entries.size()];
        bestRanks = new int[entries.size()];
        worstRanks = new int[entries.size()];
        for (int first = 0; first < entries.size(); first++) {
            mutableIndices.put(entries.get(first), first);
            bestRanks[first] = 1;
            worstRanks[first] = 1;
            for (int second = 0; second < entries.size(); second++) {
                final int decision = first == second ? 0 : Integer.signum(comparator.compare(entries.get(first), entries.get(second)));
                decisions[first][second] = decision;
                if (decision > 0) {
                    bestRanks[first]++;
                }
                if (first != second && decision >= 0) {
                    worstRanks[first]++;
                }
            }
        }
        indices = Collections.unmodifiableMap(mutableIndices);
    }

    /**
     * Calculates Qualification using {@link QualificationTiePolicy#A8}: after fleet precedence,
     * participation and total points, compare best scores (Appendix A8.1), then last-race scores
     * (Appendix A8.2). A remaining tie stays unresolved rather than being decided by display order.
     * This selects the comparison policy, not a replacement for the context's scoring scheme.
     *
     * @param context
     *            owning calculation supplying the original leaderboard, scoring scheme and captured points
     * @param columns
     *            Qualification columns in leaderboard order, excluding Finals columns
     * @return independently calculated Qualification comparisons and rank bounds for all leaderboard competitors
     */
    public static IndependentRankingResult qualification(final LeaderboardRankingRuleContext context, final List<RaceColumn> columns) {
        return qualification(context, columns, QualificationTiePolicy.A8.getRankingPolicy());
    }

    /**
     * Calculates Qualification using the source format's explicit sporting comparison policy and the
     * scoring scheme supplied by {@code context}. For example,
     * {@link QualificationTiePolicy#A82_ONLY} omits best-score comparisons without changing a
     * Finals A8.1 decision. The policy must satisfy {@link LeaderboardRankingPolicy}'s fleet-preparation
     * requirements and must not include display-only ordering: a remaining Qualification tie must
     * remain visible to the rules that use this result for advancement or Finals tie-breaking.
     * Configured scoring factors, carried points and per-Series discard settings still belong to the
     * leaderboard. This method neither creates a new {@link LowPoint} scheme nor changes event settings.
     *
     * @param context
     *            owning calculation supplying the original leaderboard, scoring scheme and captured points
     * @param columns
     *            Qualification columns in leaderboard order, excluding Finals columns
     * @param policy
     *            sporting rules to apply in order; the caller is responsible for their compatibility
     *            with the source stage and the context's scoring scheme
     * @return independently calculated Qualification comparisons and rank bounds for all leaderboard competitors
     */
    public static IndependentRankingResult qualification(final LeaderboardRankingRuleContext context, final List<RaceColumn> columns,
            final LeaderboardRankingPolicy policy) {
        final LeaderboardRankingPolicyContext selection = new LeaderboardRankingPolicyContext(context.getCapturedLeaderboard(), columns,
                context.getTimePoint(), context.isNullScoresAreBetter());
        final ComposedLeaderboardTotalRankCalculation calculation = new ComposedLeaderboardTotalRankCalculation(
                context.getCapturedLeaderboard(), context::getCapturedLeaderboard, context.getTimePoint(),
                context.getScoringScheme(), context.isNullScoresAreBetter(), columns, context::getTotalPoints,
                context.getTrackingCache(), policy, selection);
        return new IndependentRankingResult(context.getCapturedLeaderboard().getCompetitors(), calculation::compare);
    }

    /**
     * Returns the stored sporting comparison: -1 if {@code first} ranks better, +1 if it ranks worse,
     * or zero if the source rules did not separate the competitors. Both must belong to this result.
     * Comparing a competitor with itself returns zero without consulting the source comparator.
     */
    @Override
    public int compare(final Competitor first, final Competitor second) {
        return decisions[indices.get(first)][indices.get(second)];
    }

    /**
     * Returns one plus the number of opponents ranked strictly ahead of {@code competitor}.
     * For example, one better opponent and one tied opponent give a best rank of 2.
     * The competitor must belong to this result; see the class documentation for consistency assumptions.
     */
    public int getBestRank(final Competitor competitor) {
        return bestRanks[indices.get(competitor)];
    }

    /** Whether the competitor belongs to the source population captured by this result. */
    public boolean contains(final Competitor competitor) {
        return indices.containsKey(competitor);
    }

    /**
     * Returns {@link #getBestRank} plus the number of other competitors tied with {@code competitor}.
     * For example, one better opponent and one tied opponent give a worst rank of 3.
     * The competitor must belong to this result; see the class documentation for consistency assumptions.
     */
    public int getWorstRank(final Competitor competitor) {
        return worstRanks[indices.get(competitor)];
    }
}
