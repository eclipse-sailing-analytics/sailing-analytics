package com.sap.sailing.domain.leaderboard.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import com.sap.sailing.domain.leaderboard.RankingResultDefinition;
import com.sap.sailing.domain.leaderboard.RankingRuleContext;

/**
 * Deterministic dependency/lifecycle checks for the calculation-local result resolver. In particular,
 * a second evaluator must be able to complete while the first is suspended inside a domain callback;
 * holding a resolver monitor or awaiting its unfinished future would deadlock that callback dependency.
 */
class CalculationLocalRankingResultsTest {
    @Test
    void completedResultsAreReusedButSeparateCalculationsRemainIndependent() {
        final AtomicInteger calls = new AtomicInteger();
        final RankingRuleContext context = mock(RankingRuleContext.class);
        final RankingResultDefinition<Integer> definition = new RankingResultDefinition<>(ignored -> calls.incrementAndGet());
        final CalculationLocalRankingResults first = new CalculationLocalRankingResults();
        assertEquals(/* expected */ 0, calls.get());
        assertEquals(Integer.valueOf(/* i */ 1), first.get(definition, context));
        assertEquals(Integer.valueOf(/* i */ 1), first.get(definition, context));
        assertEquals(Integer.valueOf(/* i */ 2), new CalculationLocalRankingResults().get(definition, context));
    }

    @Test
    void recursiveDependenciesFailAndDoNotPoisonLaterRequests() {
        final CalculationLocalRankingResults results = new CalculationLocalRankingResults();
        final RankingRuleContext context = mock(RankingRuleContext.class);
        final AtomicReference<RankingResultDefinition<Integer>> first = new AtomicReference<>();
        final RankingResultDefinition<Integer> second = new RankingResultDefinition<>(ctx -> results.get(first.get(), ctx));
        first.set(new RankingResultDefinition<>(ctx -> results.get(second, ctx)));
        assertThrows(IllegalStateException.class, () -> results.get(first.get(), context));
        assertThrows(IllegalStateException.class, () -> results.get(first.get(), context));
        assertEquals(Integer.valueOf(/* i */ 7), results.get(new RankingResultDefinition<>(ignored -> 7), context));
    }

    @Test
    void failedEvaluatorCanBeRetriedWithoutPublishingPartialEvidence() {
        final CalculationLocalRankingResults results = new CalculationLocalRankingResults();
        final RankingRuleContext context = mock(RankingRuleContext.class);
        final AtomicInteger calls = new AtomicInteger();
        final RankingResultDefinition<Integer> definition = new RankingResultDefinition<>(ignored -> {
            if (calls.incrementAndGet() == 1) {
                throw new IllegalArgumentException("incomplete source result");
            }
            return 7;
        });
        assertThrows(IllegalArgumentException.class, () -> results.get(definition, context));
        assertEquals(Integer.valueOf(/* i */ 7), results.get(definition, context));
        assertEquals(Integer.valueOf(/* i */ 7), results.get(definition, context));
        assertEquals(/* expected */ 2, calls.get());
    }

    @Test
    void competingRequestCompletesWhileFirstCallbackIsBlockedAndOlderCompletionCannotReplaceIt() throws Exception {
        final CalculationLocalRankingResults results = new CalculationLocalRankingResults();
        final RankingRuleContext context = mock(RankingRuleContext.class);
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
            final Future<Object> first = threads.submit(() -> results.get(definition, context));
            assertTrue(firstEntered.await(/* timeout */ 10, TimeUnit.SECONDS));
            final Future<Object> second = threads.submit(() -> results.get(definition, context));
            final Object published = second.get(/* timeout */ 10, TimeUnit.SECONDS);
            releaseFirst.countDown();
            assertSame(published, first.get(/* timeout */ 10, TimeUnit.SECONDS));
            assertSame(published, results.get(definition, context));
            assertEquals(/* expected */ 2, calls.get());
        } finally {
            releaseFirst.countDown();
            threads.shutdownNow();
            assertTrue(threads.awaitTermination(/* timeout */ 10, TimeUnit.SECONDS));
        }
    }
}
