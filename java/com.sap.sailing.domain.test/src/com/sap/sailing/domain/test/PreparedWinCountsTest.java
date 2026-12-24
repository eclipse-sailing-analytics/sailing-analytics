package com.sap.sailing.domain.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.stream.Stream;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.Fleet;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.common.MaxPointsReason;
import com.sap.sailing.domain.leaderboard.Leaderboard;
import com.sap.sailing.domain.leaderboard.ScoringScheme;
import com.sap.sailing.domain.leaderboard.impl.FleetRaceRanking;
import com.sap.sailing.domain.leaderboard.impl.LowPoint2026OlympicKiteAndIQFoil;
import com.sap.sailing.domain.leaderboard.impl.LowPointFirstToWinThreeRaces;
import com.sap.sailing.domain.leaderboard.impl.LowPointFirstToWinThreeRacesA82Only;
import com.sap.sse.common.TimePoint;
import com.sap.sse.common.impl.MillisecondsTimePoint;

/**
 * Compares bulk winner recognition with the original public callback for every sailor, including
 * fleet-local ties, unassigned sailors, missing scores, penalties and manual carries. A counted score
 * supplier catches hidden population scans even when the final independent-result sort is fast.
 */
class PreparedWinCountsTest {
    private static final TimePoint TIME = new MillisecondsTimePoint(/* millis */ 2000);

    @TestFactory
    Stream<DynamicTest> bulkRecognitionMatchesCallbacksWithoutRepeatedPopulationScans() {
        return Stream.of(new LowPointFirstToWinThreeRaces(), new LowPointFirstToWinThreeRacesA82Only(),
                new LowPoint2026OlympicKiteAndIQFoil()).flatMap((final ScoringScheme preset) ->
                        Stream.of(preset, spy(preset)).flatMap((final ScoringScheme scheme) -> Stream.of(/* values */ 200, 400, 800)
                                .map((final Integer size) -> DynamicTest.dynamicTest(scheme.getType() + " / "
                                        + (scheme == preset ? "preset" : "subclass") + " / " + size, () -> verify(scheme, preset, size)))));
    }

    private void verify(final ScoringScheme scheme, final ScoringScheme reference, final int size) {
        final List<Competitor> sailors = LeaderboardScoringAndRankingTestBase.createCompetitors(size);
        final Leaderboard leaderboard = mock(Leaderboard.class, withSettings().stubOnly());
        final RaceColumn column = mock(RaceColumn.class, withSettings().stubOnly());
        final Fleet firstFleet = mock(Fleet.class);
        final Fleet secondFleet = mock(Fleet.class);
        final Map<Competitor, Double> points = new HashMap<>();
        final Map<Competitor, Fleet> fleets = new HashMap<>();
        when(leaderboard.getCompetitors()).thenReturn(sailors);
        when(leaderboard.getRaceColumns()).thenReturn(Arrays.asList(column));
        when(leaderboard.getTrackedRank(any(Competitor.class), eq(column), eq(TIME), any())).thenReturn(/* value */ 1);
        for (int index = 0; index < size; index++) {
            final Competitor competitor = sailors.get(index);
            points.put(competitor, index % 11 == 0 ? null : 2.0 + (index % 5) * 0.00001);
            fleets.put(competitor, index % 3 == 0 ? null : index % 3 == 1 ? firstFleet : secondFleet);
        }
        when(column.getFleetOfCompetitor(any(Competitor.class))).thenAnswer(invocation -> fleets.get(invocation.getArgument(/* index */ 0)));
        final AtomicInteger reads = new AtomicInteger();
        final Function<Competitor, Double> counted = competitor -> {
            reads.incrementAndGet();
            return points.get(competitor);
        };
        final Map<Competitor, Integer> prepared = scheme.prepareWinCounts(leaderboard, column, TIME, counted, /* cache */ null).get();
        assertTrue(reads.get() <= 2 * size, "Bulk score reads: " + reads.get());
        for (final Competitor competitor : sailors) {
            assertEquals(reference.getWinCount(leaderboard, competitor, column, points.get(competitor), TIME,
                    points::get, /* cache */ null), prepared.get(competitor).intValue());
        }
        final AtomicInteger comparisons = new AtomicInteger();
        final FleetRaceRanking ranks = new FleetRaceRanking(sailors, column, points::get, (first, second) -> {
            comparisons.incrementAndGet();
            return reference.getScoreComparator(/* nullScoresAreBetter */ false).compare(first, second);
        }, (first, second) -> 0);
        final int ceilingLog2 = 32 - Integer.numberOfLeadingZeros(size - 1);
        assertTrue(comparisons.get() <= 2 * size * (ceilingLog2 + 1), "Fleet rank comparisons: " + comparisons.get());
        for (final Competitor competitor : sailors) {
            if (points.get(competitor) != null) {
                int better = 0;
                int tied = 0;
                for (final Competitor other : sailors) {
                    if (fleets.get(other) == fleets.get(competitor)) {
                        final int comparison = reference.getScoreComparator(/* nullScoresAreBetter */ false)
                                .compare(points.get(other), points.get(competitor));
                        if (comparison < 0) {
                            better++;
                        } else if (comparison == 0) {
                            tied++;
                        }
                    }
                }
                assertEquals(better + 1, ranks.getBestRank(competitor).intValue());
                assertEquals(better + tied, ranks.getWorstRank(competitor).intValue());
            }
        }
        when(column.isCarryForward()).thenReturn(/* value */ true);
        final Map<Competitor, Integer> carries = scheme.prepareWinCounts(leaderboard, column, TIME, points::get, /* cache */ null).get();
        for (final Competitor competitor : sailors) {
            assertEquals(reference.getWinCount(leaderboard, competitor, column, points.get(competitor), TIME,
                    points::get, /* cache */ null), carries.get(competitor).intValue());
        }
    }

    @Test
    void ineligibleSoleLeaderDoesNotAwardAWinToTheRunnerUpAndTiedLeadersDifferByFormat() {
        final List<Competitor> sailors = LeaderboardScoringAndRankingTestBase.createCompetitors(/* numberOfCompetitorsToCreate */ 3);
        final Leaderboard leaderboard = mock(Leaderboard.class);
        final RaceColumn race = mock(RaceColumn.class);
        final Map<Competitor, Double> points = new HashMap<>();
        when(leaderboard.getCompetitors()).thenReturn(sailors);
        when(leaderboard.getRaceColumns()).thenReturn(Arrays.asList(race));
        points.put(sailors.get(/* index */ 0), /* value */ 1.0);
        points.put(sailors.get(/* index */ 1), /* value */ 2.0);
        points.put(sailors.get(/* index */ 2), /* value */ 3.0);
        when(leaderboard.getMaxPointsReason(sailors.get(/* index */ 0), race, TIME)).thenReturn(MaxPointsReason.DSQ);
        final ScoringScheme olympic = new LowPoint2026OlympicKiteAndIQFoil();
        assertTrue(olympic.prepareWinCounts(leaderboard, race, TIME, points::get, /* cache */ null).get()
                .values().stream().allMatch(count -> count == 0));
        when(leaderboard.getMaxPointsReason(sailors.get(/* index */ 0), race, TIME)).thenReturn(/* value */ null);
        points.put(sailors.get(/* index */ 1), /* value */ 1.0);
        when(leaderboard.getTrackedRank(sailors.get(/* index */ 0), race, TIME, /* cache */ null)).thenReturn(/* value */ 2);
        when(leaderboard.getTrackedRank(sailors.get(/* index */ 1), race, TIME, /* cache */ null)).thenReturn(/* value */ 1);
        assertTrue(olympic.prepareWinCounts(leaderboard, race, TIME, points::get, /* cache */ null).get()
                .values().stream().allMatch(count -> count == 0));
        final ScoringScheme historical = new LowPointFirstToWinThreeRaces();
        final Map<Competitor, Integer> counts = historical.prepareWinCounts(leaderboard, race, TIME, points::get, /* cache */ null).get();
        assertEquals(Integer.valueOf(/* i */ 0), counts.get(sailors.get(/* index */ 0)));
        assertEquals(Integer.valueOf(/* i */ 1), counts.get(sailors.get(/* index */ 1)));
        assertFalse(counts.get(sailors.get(/* index */ 2)) > 0);
    }
}
