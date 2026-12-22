package com.sap.sailing.domain.test;

import static com.sap.sailing.domain.leaderboard.impl.DefaultLeaderboardRankingRules.AUTHORITATIVE_FLEETS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.leaderboard.Leaderboard;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingPolicy;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingPolicyContext;
import com.sap.sailing.domain.leaderboard.RankingResultDefinition;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingRuleContext;
import com.sap.sailing.domain.leaderboard.ScoringScheme;
import com.sap.sailing.domain.leaderboard.impl.LeaderboardTotalRankComparator;
import com.sap.sailing.domain.leaderboard.impl.ThresholdBasedResultDiscardingRuleImpl;

/**
 * Exercises calculation-local dependent results through the public ranking-extension API, as a rule
 * supplied by the separate domain-test bundle would use them. A real comparator supplies its context
 * to a capturing rule; every request then reaches the production resolver through
 * {@link LeaderboardRankingRuleContext#getResult(RankingResultDefinition)}. The implementation remains private
 * to the domain bundle: sharing its Java package name would not grant package-private access when
 * the two bundles have different class loaders, as they do in the Tycho test runtime.
 * <p>
 * These are deterministic dependency/lifecycle checks. In particular,
 * a second evaluator must be able to complete while the first is suspended inside a domain callback;
 * holding a resolver monitor or awaiting its unfinished future would deadlock that callback dependency.
 */
class CalculationLocalRankingResultsTest {
    @Test
    void completedResultsAreReusedButSeparateCalculationsRemainIndependent() {
        final AtomicInteger calls = new AtomicInteger();
        final RankingResultDefinition<Integer> definition = new RankingResultDefinition<>(ignored -> calls.incrementAndGet());
        final LeaderboardRankingRuleContext first = newCalculationContext();
        assertEquals(/* expected */ 0, calls.get());
        assertEquals(Integer.valueOf(/* i */ 1), first.getResult(definition));
        assertEquals(Integer.valueOf(/* i */ 1), first.getResult(definition));
        assertEquals(Integer.valueOf(/* i */ 2), newCalculationContext().getResult(definition));
    }

    @Test
    void recursiveDependenciesFailAndDoNotPoisonLaterRequests() {
        final LeaderboardRankingRuleContext context = newCalculationContext();
        final AtomicReference<RankingResultDefinition<Integer>> first = new AtomicReference<>();
        final RankingResultDefinition<Integer> second = new RankingResultDefinition<>(ctx -> ctx.getResult(first.get()));
        first.set(new RankingResultDefinition<>(ctx -> ctx.getResult(second)));
        assertThrows(IllegalStateException.class, () -> context.getResult(first.get()));
        assertThrows(IllegalStateException.class, () -> context.getResult(first.get()));
        assertEquals(Integer.valueOf(/* i */ 7), context.getResult(new RankingResultDefinition<>(ignored -> 7)));
    }

    @Test
    void failedEvaluatorCanBeRetriedWithoutPublishingPartialEvidence() {
        final LeaderboardRankingRuleContext context = newCalculationContext();
        final AtomicInteger calls = new AtomicInteger();
        final RankingResultDefinition<Integer> definition = new RankingResultDefinition<>(ignored -> {
            if (calls.incrementAndGet() == 1) {
                throw new IllegalArgumentException("incomplete source result");
            }
            return 7;
        });
        assertThrows(IllegalArgumentException.class, () -> context.getResult(definition));
        assertEquals(Integer.valueOf(/* i */ 7), context.getResult(definition));
        assertEquals(Integer.valueOf(/* i */ 7), context.getResult(definition));
        assertEquals(/* expected */ 2, calls.get());
    }

    @Test
    void competingRequestCompletesWhileFirstCallbackIsBlockedAndOlderCompletionCannotReplaceIt() throws Exception {
        final LeaderboardRankingRuleContext context = newCalculationContext();
        final CountDownLatch firstEntered = new CountDownLatch(/* count */ 1);
        final CountDownLatch releaseFirst = new CountDownLatch(/* count */ 1);
        final AtomicInteger calls = new AtomicInteger();
        final RankingResultDefinition<Object> definition = new RankingResultDefinition<>(ignored -> {
            if (calls.incrementAndGet() == 1) {
                firstEntered.countDown();
                try {
                    assertTrue(releaseFirst.await(/* timeout */ 10, TimeUnit.SECONDS));
                } catch (final InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(e);
                }
            }
            return new Object();
        });
        final ExecutorService threads = Executors.newFixedThreadPool(/* nThreads */ 2);
        try {
            final Future<Object> first = threads.submit(() -> context.getResult(definition));
            assertTrue(firstEntered.await(/* timeout */ 10, TimeUnit.SECONDS));
            final Future<Object> second = threads.submit(() -> context.getResult(definition));
            final Object published = second.get(/* timeout */ 10, TimeUnit.SECONDS);
            releaseFirst.countDown();
            assertSame(published, first.get(/* timeout */ 10, TimeUnit.SECONDS));
            assertSame(published, context.getResult(definition));
            assertEquals(/* expected */ 2, calls.get());
        } finally {
            releaseFirst.countDown();
            threads.shutdownNow();
            assertTrue(threads.awaitTermination(/* timeout */ 10, TimeUnit.SECONDS));
        }
    }

    private LeaderboardRankingRuleContext newCalculationContext() {
        final AtomicReference<LeaderboardRankingRuleContext> captured = new AtomicReference<>();
        final ScoringScheme scheme = mock(ScoringScheme.class);
        when(scheme.getLeaderboardRankingPolicy(any(LeaderboardRankingPolicyContext.class))).thenReturn(Optional.of(new LeaderboardRankingPolicy(
                Arrays.asList(AUTHORITATIVE_FLEETS, (context, comparison) -> {
                    captured.set(context);
                    return 0;
                }))));
        final Leaderboard leaderboard = mock(Leaderboard.class);
        final List<Competitor> competitors = Arrays.asList(mock(Competitor.class), mock(Competitor.class));
        when(leaderboard.getCompetitors()).thenReturn(competitors);
        when(leaderboard.getScoringScheme()).thenReturn(scheme);
        when(leaderboard.getResultDiscardingRule()).thenReturn(new ThresholdBasedResultDiscardingRuleImpl(new int[0]));
        final LeaderboardTotalRankComparator comparator = new LeaderboardTotalRankComparator(leaderboard,
                /* timePoint */ null, scheme, /* nullScoresAreBetter */ false, Collections.emptyList(), /* cache */ null);
        assertNull(captured.get(), "Construction must not evaluate ranking rules");
        comparator.compare(competitors.get(/* index */ 0), competitors.get(/* index */ 1));
        assertNotNull(captured.get(), "The rule must receive the production calculation's public context");
        return captured.get();
    }
}
