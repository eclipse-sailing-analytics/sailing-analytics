package com.sap.sailing.domain.leaderboard;

/**
 * One independently implementable decision in a leaderboard's pairwise ranking policy. A scoring
 * scheme supplies an ordered {@link LeaderboardRankingPolicy}; its rules may combine the standard implementations
 * with algorithms supplied by another OSGi bundle. Implementations need only this exported API, not
 * access to the calculation implementation or its mutable caches.
 * <p>
 * A negative result means {@link LeaderboardRankComparison#getO1() o1} ranks better than
 * {@link LeaderboardRankComparison#getO2() o2}; a positive result means o1 ranks worse than o2.
 * Zero leaves the decision to the next rule. Only the sign is significant. Zero alone does not
 * establish a shared sporting rank. The executor returns the first non-zero result unchanged,
 * propagates exceptions, and returns zero if all rules leave the comparison undecided.
 * <p>
 * The context and evidence belong to the same invocation. Do not retain the evidence, mutate its
 * {@link LeaderboardRankComparison score sequences}, entries or domain objects, or modify the context's collections.
 * A policy may be shared across comparators and threads, so its rules must be immutable or otherwise safe for concurrent
 * reuse; calculation data belongs in the supplied context. Resolving a policy must not evaluate dependent results.
 * Such results can be requested lazily while comparing, using the context's documented services.
 * <p>
 * With the existing preparation contract, an authoritative fleet decision can stop preparation
 * before all columns have been processed. {@link LeaderboardRankingPolicy} therefore requires the standard
 * authoritative-fleet rule before any extensible decisions. All subsequently invoked rules receive
 * evidence prepared from every selected column. This does not mean that each competitor has a score
 * in every column: missing and invalid scores are omitted according to the evidence contract.
 * <p>
 * Implementations are responsible for their sporting applicability, input scope, numerical and
 * missing-score semantics, and compatibility with the other rules in their policy. In particular,
 * filtering a tie-breaking view must retain the governing calculation's discard decisions; asking
 * for an independent result requires that result's own population, preparation and ranking rules.
 */
@FunctionalInterface
public interface LeaderboardRankingRule {
    /**
     * Makes this rule's decision only; the policy executor owns advancement to the next rule.
     *
     * @param context read-only access to this calculation's providers, prepared values and lazy services
     * @param comparison pair-specific evidence; its argument positions imply no better/worse ranking
     * @return negative if o1 ranks better than o2, positive if o1 ranks worse than o2, or zero if undecided
     */
    int compare(final LeaderboardRankingRuleContext context, final LeaderboardRankComparison comparison);
}
