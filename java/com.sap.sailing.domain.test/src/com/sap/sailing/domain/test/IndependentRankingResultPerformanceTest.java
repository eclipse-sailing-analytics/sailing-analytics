package com.sap.sailing.domain.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.leaderboard.impl.IndependentRankingResult;
import com.sap.sailing.domain.leaderboard.impl.LowPoint;
import com.sap.sailing.domain.leaderboard.impl.StagePromotionConnection;

/**
 * Checks the independent sporting result against direct pair-count ranks, rather than another sorting
 * implementation. Deterministic comparison budgets make a return to a quadratic matrix fail regardless
 * of machine speed. Populations include the 200-sailor review requirement and successive doublings,
 * with different insertion orders, unresolved sporting groups and intentional fractional corrections.
 */
class IndependentRankingResultPerformanceTest {
    @TestFactory
    Stream<DynamicTest> sourceComparisonsStaySubquadraticAndAllPairResultsAndBoundsAgree() {
        return IntStream.of(/* values */ 0, 1, 200, 400, 800).boxed().flatMap(size ->
                Stream.of("sorted", "reversed", "shuffled", "tied", "mixed").map(order ->
                        DynamicTest.dynamicTest(size + " competitors / " + order, () -> verify(size, order))));
    }

    private void verify(final int size, final String order) {
        final List<Competitor> original = LeaderboardScoringAndRankingTestBase.createCompetitors(size);
        final Map<Competitor, Integer> scores = new HashMap<>();
        for (int index = 0; index < size; index++) {
            scores.put(original.get(index), order.equals("tied") ? 0 : order.equals("mixed") ? index / 3 : index);
        }
        final List<Competitor> supplied = new ArrayList<>(original);
        if (order.equals("reversed")) {
            Collections.reverse(supplied);
        } else if (order.equals("shuffled") || order.equals("mixed")) {
            Collections.shuffle(supplied, new Random(/* seed */ 5788));
        }
        final List<Competitor> inputOrder = new ArrayList<>(supplied);
        final Comparator<Competitor> sourceOrder = Comparator.comparingInt(scores::get);
        final AtomicInteger calls = new AtomicInteger();
        final IndependentRankingResult result = new IndependentRankingResult(supplied, (first, second) -> {
            calls.incrementAndGet();
            return sourceOrder.compare(first, second);
        });
        final int constructionCalls = calls.get();
        final int ceilingLog2 = size < 2 ? 0 : 32 - Integer.numberOfLeadingZeros(size - 1);
        assertTrue(constructionCalls <= 2 * size * (ceilingLog2 + 1), "Source comparisons: " + constructionCalls);
        assertEquals(inputOrder, supplied, "Constructing a result must not reorder the caller's population");
        for (final Competitor first : original) {
            int better = 0;
            int tied = 0;
            for (final Competitor second : original) {
                final int expected = sourceOrder.compare(first, second);
                assertEquals(Integer.signum(expected), result.compare(first, second));
                if (expected > 0) {
                    better++;
                } else if (expected == 0) {
                    tied++;
                }
            }
            assertEquals(better + 1, result.getBestRank(first));
            assertEquals(better + tied, result.getWorstRank(first));
        }
        supplied.clear();
        assertEquals(constructionCalls, calls.get(), "Completed queries must not call the source comparator");
        if (!original.isEmpty()) {
            assertTrue(result.contains(original.get(/* index */ 0)));
        }
    }

    @Test
    void fractionalCorrectionsRemainDecisiveAndCompletedEvidenceIsIndependentOfLaterEdits() {
        final List<Competitor> sailors = LeaderboardScoringAndRankingTestBase.createCompetitors(/* numberOfCompetitorsToCreate */ 6);
        final List<Double> values = Arrays.asList(/* values */ 7.001, 7.0001, 7.00001, 7.0, 6.99999, 6.9999);
        final Map<Competitor, Double> scores = new HashMap<>();
        for (int index = 0; index < sailors.size(); index++) {
            scores.put(sailors.get(index), values.get(index));
        }
        final Comparator<Double> scoreOrder = new LowPoint().getScoreComparator(/* nullScoresAreBetter */ false);
        final IndependentRankingResult result = new IndependentRankingResult(sailors,
                (first, second) -> scoreOrder.compare(scores.get(first), scores.get(second)));
        for (int index = 0; index < sailors.size(); index++) {
            assertEquals(sailors.size() - index, result.getBestRank(sailors.get(index)));
            assertEquals(sailors.size() - index, result.getWorstRank(sailors.get(index)));
        }
        scores.replaceAll((competitor, score) -> 7.0);
        assertEquals(/* expected */ 1, result.compare(sailors.get(/* index */ 0), sailors.get(/* index */ 5)));
        final IndependentRankingResult corrected = new IndependentRankingResult(sailors,
                (first, second) -> scoreOrder.compare(scores.get(first), scores.get(second)));
        assertEquals(/* expected */ 1, corrected.getBestRank(sailors.get(/* index */ 0)));
        assertEquals(/* expected */ 6, corrected.getWorstRank(sailors.get(/* index */ 0)));
    }

    @Test
    void unresolvedTieCrossingAdvancementBoundaryDoesNotChooseByInsertionOrDisplayOrder() {
        final List<Competitor> sailors = LeaderboardScoringAndRankingTestBase.createCompetitors(/* numberOfCompetitorsToCreate */ 4);
        final Map<Competitor, Integer> scores = new HashMap<>();
        scores.put(sailors.get(/* index */ 0), /* value */ 1);
        scores.put(sailors.get(/* index */ 1), /* value */ 2);
        scores.put(sailors.get(/* index */ 2), /* value */ 2);
        scores.put(sailors.get(/* index */ 3), /* value */ 4);
        final IndependentRankingResult result = new IndependentRankingResult(sailors, Comparator.comparingInt(scores::get));
        final StagePromotionConnection two = new StagePromotionConnection(/* sourceStage */ 0, /* destinationStage */ 1,
                /* firstRank */ 1, /* lastRank */ 2);
        final StagePromotionConnection three = new StagePromotionConnection(/* sourceStage */ 0, /* destinationStage */ 1,
                /* firstRank */ 1, /* lastRank */ 3);
        assertTrue(two.promotes(sailors.get(/* index */ 0), result));
        for (int index = 1; index <= 2; index++) {
            assertFalse(two.promotes(sailors.get(index), result));
            assertTrue(three.promotes(sailors.get(index), result));
        }
    }
}
