package com.sap.sailing.domain.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Stream;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.leaderboard.impl.FlexibleLeaderboardImpl;
import com.sap.sailing.domain.leaderboard.impl.LeaderboardTotalRankComparator;
import com.sap.sailing.domain.leaderboard.impl.LowPoint2026OlympicKiteAndIQFoil;
import com.sap.sailing.domain.leaderboard.impl.ThresholdBasedResultDiscardingRuleImpl;
import com.sap.sailing.domain.test.mock.MockedTrackedRaceWithStartTimeAndRanks;
import com.sap.sse.common.TimePoint;
import com.sap.sse.common.Util;
import com.sap.sse.common.impl.MillisecondsTimePoint;

/**
 * Exercises the actual Olympic calculation, including lazy Qualification, active Final evidence and
 * display preparation. Counts population visits and source-comparison carried-point reads, so an inner
 * quadratic helper cannot hide behind an efficient outer sort. Absolute timing is deliberately not an assertion.
 */
class RankingPopulationWorkTest {
    private static final TimePoint START = new MillisecondsTimePoint(/* millis */ 1000);
    private static final TimePoint AFTER = new MillisecondsTimePoint(/* millis */ 2000);

    /** Counts the real callback work without Mockito recording every internal leaderboard invocation. */
    private static class CountingLeaderboard extends FlexibleLeaderboardImpl {
        private static final long serialVersionUID = -423723573167867676L;
        private int visits;
        private int sourceReads;

        private CountingLeaderboard(final LowPoint2026OlympicKiteAndIQFoil scheme) {
            super("Population budget", new ThresholdBasedResultDiscardingRuleImpl(new int[0]), scheme, /* courseArea */ null);
        }

        @Override
        public Iterable<Competitor> getCompetitors() {
            final Iterable<Competitor> population = super.getCompetitors();
            return () -> new Iterator<Competitor>() {
                private final Iterator<Competitor> delegate = population.iterator();

                @Override
                public boolean hasNext() {
                    return delegate.hasNext();
                }

                @Override
                public Competitor next() {
                    visits++;
                    return delegate.next();
                }
            };
        }

        @Override
        public double getCarriedPoints(final Competitor competitor) {
            sourceReads++;
            return super.getCarriedPoints(competitor);
        }
    }

    @TestFactory
    Stream<DynamicTest> olympicRankingAndDisplayedTotalsSharePopulationEvidence() {
        return Stream.of(/* values */ 200, 400, 800).map(size -> DynamicTest.dynamicTest(size + " sailors", () -> verify(size)));
    }

    private void verify(final int size) {
        final List<Competitor> sailors = LeaderboardScoringAndRankingTestBase.createCompetitors(size);
        final LowPoint2026OlympicKiteAndIQFoil scheme = new LowPoint2026OlympicKiteAndIQFoil();
        final CountingLeaderboard original = new CountingLeaderboard(scheme);
        original.addRace(new MockedTrackedRaceWithStartTimeAndRanks(START, sailors), "Q", /* medalRace */ false);
        original.addRaceColumn("QF", /* medalRace */ true);
        original.addRaceColumn("SF", /* medalRace */ true);
        final RaceColumn carry = original.addRaceColumn("Carry", /* medalRace */ true);
        final List<Competitor> finalists = sailors.subList(/* fromIndex */ 0, /* toIndex */ 4);
        for (final Competitor competitor : finalists) {
            original.getScoreCorrection().correctScore(competitor, carry, /* correctedScore */ 0.0);
        }
        final RaceColumn first = original.addRace(new MockedTrackedRaceWithStartTimeAndRanks(START, finalists), "F1", /* medalRace */ true);
        final List<Competitor> secondOrder = Arrays.asList(sailors.get(/* index */ 1), sailors.get(/* index */ 0),
                sailors.get(/* index */ 2), sailors.get(/* index */ 3));
        original.addRace(new MockedTrackedRaceWithStartTimeAndRanks(START, secondOrder), "F2", /* medalRace */ true);
        final CountingLeaderboard leaderboard = original;
        final List<Competitor> population = new ArrayList<>(Util.asList(original.getCompetitors()));
        leaderboard.visits = 0;
        leaderboard.sourceReads = 0;
        final LeaderboardTotalRankComparator ranking = new LeaderboardTotalRankComparator(leaderboard, AFTER, scheme,
                /* nullScoresAreBetter */ false, leaderboard.getRaceColumns(), /* cache */ null);
        final List<Competitor> ranked = new ArrayList<>(population);
        ranked.sort(ranking);
        assertEquals(secondOrder, ranked.subList(/* fromIndex */ 0, /* toIndex */ 4));
        assertEquals(sailors.subList(/* fromIndex */ 4, size), ranked.subList(/* fromIndex */ 4, size));
        final int ceilingLog2 = 32 - Integer.numberOfLeadingZeros(size - 1);
        assertTrue(leaderboard.sourceReads <= 12 * size * (ceilingLog2 + 1), "Source comparison reads: " + leaderboard.sourceReads);
        assertTrue(leaderboard.visits <= 100 * size, "Ranking population visits: " + leaderboard.visits);
        leaderboard.visits = 0;
        final Function<Competitor, Double> totals = scheme.prepareNetPoints(leaderboard, leaderboard.getRaceColumns(), AFTER).get();
        for (int index = 0; index < sailors.size(); index++) {
            final double expected = index < 2 ? 1.0 : index < 4 ? 0.0 : index + 1.0;
            assertEquals(expected, totals.apply(sailors.get(index)).doubleValue());
        }
        assertTrue(leaderboard.visits <= 40 * size, "Display population visits: " + leaderboard.visits);
        // Rebuilding after an epsilon correction must change the Final's recognized winner and order.
        original.getScoreCorrection().correctScore(sailors.get(/* index */ 1), first, /* correctedScore */ 0.99999);
        final Function<Competitor, Double> corrected = scheme.prepareNetPoints(original, original.getRaceColumns(), AFTER).get();
        assertEquals(/* expected */ 2.0, corrected.apply(sailors.get(/* index */ 1)).doubleValue());
        assertEquals(/* expected */ 1.0, totals.apply(sailors.get(/* index */ 1)).doubleValue());
    }
}
