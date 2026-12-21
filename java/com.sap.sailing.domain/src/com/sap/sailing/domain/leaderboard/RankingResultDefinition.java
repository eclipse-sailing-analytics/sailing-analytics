package com.sap.sailing.domain.leaderboard;

import java.util.Objects;
import java.util.function.Function;

/**
 * Identity of a lazily requested, calculation-local dependent result. A scheme may retain this immutable
 * definition in a reusable rule; computed evidence belongs to the {@link LeaderboardRankingRuleContext} instead.
 * For example, an elimination rule can request one independent Qualification result with its original
 * population, selected Qualification columns and authoritative discard pools, then use it for both
 * promotion protection and tie-breaking.
 * <p>
 * The evaluator must produce non-null read-only evidence and must not mutate the domain. Dependencies
 * are requested through {@link LeaderboardRankingRuleContext#getResult}. A cycle is rejected rather than waiting
 * for an unfinished result. Concurrent first requests may evaluate independently; only one completed
 * result is published, so evaluators must tolerate duplicate evaluation. No domain callback runs under
 * a resolver lock and callers never wait for another thread's unfinished evaluator.
 * <p>
 * This class is final specifically to preserve identity-based cache keys: overriding equality or the
 * evaluator could alias distinct sporting results or change a definition after publication. Independent
 * bundles extend behavior by supplying their own evaluator and result type.
 */
public final class RankingResultDefinition<T> {
    private final Function<LeaderboardRankingRuleContext, T> evaluator;

    public RankingResultDefinition(final Function<LeaderboardRankingRuleContext, T> evaluator) {
        this.evaluator = Objects.requireNonNull(evaluator);
    }

    /** Evaluates without caching; normally invoked by the context's result resolver. */
    public T evaluate(final LeaderboardRankingRuleContext context) {
        return Objects.requireNonNull(evaluator.apply(context), "dependent ranking result");
    }
}
