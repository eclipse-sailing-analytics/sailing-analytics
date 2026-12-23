package com.sap.sailing.domain.test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;
import static org.mockito.Mockito.mock;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.leaderboard.LeaderboardRankComparison;
import com.sap.sailing.domain.leaderboard.impl.LeaderboardTotalRankComparator;
import com.sap.sse.common.Util.Pair;

/**
 * Verifies that a preemptive fleet decision prevents accidental consumption of incomplete comparison evidence.
 * Either sign of the fleet result must enforce the same boundary. A zero fleet result permits all evidence getters,
 * with score sequences exposed without adapters or copies. Reflection constructs the implementation through its own
 * bundle's class loader, avoiding a split test package or exporting an implementation solely for this test. Getter invocation uses
 * the public interface so that newly added evidence getters are included automatically in the access checks.
 */
class LeaderboardRankComparisonAccessTest {
    @TestFactory
    List<DynamicTest> partialEvidenceIsInaccessibleAfterPreemptiveFleetDecision() {
        final List<DynamicTest> result = new ArrayList<>();
        for (final int fleetResult : new int[] { -1, 0, 1 }) {
            result.add(dynamicTest("Fleet result " + fleetResult, () -> checkEvidenceAccess(fleetResult)));
        }
        return result;
    }

    private void checkEvidenceAccess(final int preemptiveFleetComparisonResult) throws Exception {
        final Competitor o1 = mock(Competitor.class);
        final Competitor o2 = mock(Competitor.class);
        final List<Pair<RaceColumn, Double>> scores = Collections.singletonList(
                new Pair<>(mock(RaceColumn.class), /* b */ 2.0));
        final LeaderboardRankComparison comparison = createComparison(o1, o2, preemptiveFleetComparisonResult, scores);
        assertTrue(comparison.getClass().desiredAssertionStatus(), "Run with -ea to check incomplete-evidence access");
        assertSame(o1, comparison.getO1());
        assertSame(o2, comparison.getO2());
        assertEquals(preemptiveFleetComparisonResult, comparison.getPreemptiveFleetComparisonResult());
        if (preemptiveFleetComparisonResult == 0) {
            assertSame(scores, comparison.getO1Scores());
            assertSame(scores, comparison.getO2Scores());
            assertSame(scores, comparison.getO1TotalPoints());
            assertSame(scores, comparison.getO2TotalPoints());
            assertSame(scores, comparison.getO1ScoringMedalRaces());
            assertSame(scores, comparison.getO2ScoringMedalRaces());
        }
        for (final Method getter : LeaderboardRankComparison.class.getMethods()) {
            final String name = getter.getName();
            final boolean alwaysAccessible = name.equals("getO1") || name.equals("getO2")
                    || name.equals("getPreemptiveFleetComparisonResult");
            if (preemptiveFleetComparisonResult != 0 && !alwaysAccessible) {
                final InvocationTargetException failure = assertThrows(InvocationTargetException.class,
                        () -> getter.invoke(comparison), name);
                assertTrue(failure.getCause() instanceof AssertionError, name + " must reject incomplete evidence");
            } else {
                assertDoesNotThrow(() -> getter.invoke(comparison), name);
            }
        }
    }

    private LeaderboardRankComparison createComparison(final Competitor o1, final Competitor o2,
            final int preemptiveFleetComparisonResult, final Iterable<Pair<RaceColumn, Double>> scores) throws Exception {
        final Class<?> implementation = Class.forName(
                "com.sap.sailing.domain.leaderboard.impl.LeaderboardRankComparisonImpl", /* initialize */ true,
                LeaderboardTotalRankComparator.class.getClassLoader());
        final Constructor<?>[] constructors = implementation.getDeclaredConstructors();
        assertEquals(/* expected */ 1, constructors.length);
        final Constructor<?> constructor = constructors[0];
        constructor.setAccessible(true);
        return (LeaderboardRankComparison) constructor.newInstance(o1, o2, preemptiveFleetComparisonResult,
                /* defaultFleetBasedComparisonResult */ 0, scores, scores, /* o1ScoreSum */ 2.0, scores,
                /* o1MedalRaceScoreSum */ 2.0, /* o1CarryForwardScoreInMedals */ null,
                scores, scores, /* o2ScoreSum */ 2.0, scores,
                /* o2MedalRaceScoreSum */ 2.0, /* o2CarryForwardScoreInMedals */ null,
                /* numberOfMedalRacesWonO1 */ 0, /* numberOfMedalRacesWonO2 */ 0,
                /* zeroBasedIndexOfLastMedalSeriesInWhichO1Scored */ -1,
                /* zeroBasedIndexOfLastMedalSeriesInWhichO2Scored */ -1);
    }
}
