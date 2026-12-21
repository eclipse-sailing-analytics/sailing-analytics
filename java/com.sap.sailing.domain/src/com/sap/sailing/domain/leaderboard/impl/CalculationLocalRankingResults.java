package com.sap.sailing.domain.leaderboard.impl;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import com.sap.sailing.domain.leaderboard.RankingResultDefinition;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingRuleContext;

/**
 * Publishes only completed dependent evidence. Evaluation happens outside map operations and without a
 * monitor, future, or wait. If two threads request the same result concurrently, both may calculate it;
 * put-if-absent selects one completed value. This avoids holding a resolver lock across scoring, race-log,
 * leaderboard or extension callbacks. A thread-local dependency path detects reentrant cycles and is
 * removed after the outermost request, including failure. Failed evaluations are not cached.
 */
class CalculationLocalRankingResults {
    private final ConcurrentMap<RankingResultDefinition<?>, Object> completed = new ConcurrentHashMap<>();
    private final ThreadLocal<Set<RankingResultDefinition<?>>> evaluating = ThreadLocal.withInitial(HashSet::new);

    @SuppressWarnings("unchecked") // Each identity key is populated only from that definition's typed evaluator.
    <T> T get(final RankingResultDefinition<T> definition, final LeaderboardRankingRuleContext context) {
        final Object cached = completed.get(definition);
        final Object result;
        if (cached == null) {
            final Set<RankingResultDefinition<?>> path = evaluating.get();
            if (!path.add(definition)) {
                throw new IllegalStateException("Cyclic dependent leaderboard result");
            }
            try {
                final T calculated = definition.evaluate(context);
                final Object existing = completed.putIfAbsent(definition, calculated);
                result = existing == null ? calculated : existing;
            } finally {
                path.remove(definition);
                if (path.isEmpty()) {
                    evaluating.remove();
                }
            }
        } else {
            result = cached;
        }
        return (T) result;
    }
}
