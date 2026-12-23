package com.sap.sailing.domain.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.leaderboard.impl.LowPointFirstToWinTwoRaces;
import com.sap.sse.common.Util.Pair;

/**
 * First-to-two breaks a points tie by carry first, then by the last scored Medal race.
 * Exercise the public callback independently of later A8 rules, which used to conceal
 * a forward iterator accidentally positioned at the end of each score list.
 */
class LowPointFirstToWinTwoRacesLastMedalRaceTest {
    @TestFactory
    Stream<DynamicTest> lastScoredMedalRacePrecedesBestScoresAndSkipsMissingAndNonMedalEntries() {
        return Stream.of(/* nullScoresAreBetter */ false, /* nullScoresAreBetter */ true).map(
                (final Boolean nullScoresAreBetter) -> DynamicTest.dynamicTest("last Medal / " + nullScoresAreBetter, () -> {
                    final RaceColumn first = column(/* medal */ true);
                    final RaceColumn last = column(/* medal */ true);
                    final RaceColumn nonMedal = column(/* medal */ false);
                    final RaceColumn pending = column(/* medal */ true);
                    final List<Pair<RaceColumn, Double>> a = Arrays.asList(new Pair<>(first, /* b */ 1.0),
                            new Pair<>(last, /* b */ 4.0), new Pair<>(nonMedal, /* b */ 1.0),
                            new Pair<>(pending, /* b */ null));
                    final List<Pair<RaceColumn, Double>> b = Arrays.asList(new Pair<>(first, /* b */ 2.0),
                            new Pair<>(last, /* b */ 3.0), new Pair<>(nonMedal, /* b */ 9.0),
                            new Pair<>(pending, /* b */ null));
                    assertEquals(/* expected */ 1, compare(a, b, nullScoresAreBetter));
                    assertEquals(/* expected */ -1, compare(b, a, nullScoresAreBetter));
                    assertEquals(/* expected */ 0, compare(a, a, nullScoresAreBetter));
                }));
    }

    @TestFactory
    Stream<DynamicTest> absentMedalScoresRespectTheNullScorePolicy() {
        return Stream.of(/* nullScoresAreBetter */ false, /* nullScoresAreBetter */ true).map(
                (final Boolean nullScoresAreBetter) -> DynamicTest.dynamicTest("missing Medal / " + nullScoresAreBetter, () -> {
                    final List<Pair<RaceColumn, Double>> scored = Collections.singletonList(
                            new Pair<>(column(/* medal */ true), /* b */ 2.0));
                    final List<Pair<RaceColumn, Double>> missing = Arrays.asList(
                            new Pair<>(column(/* medal */ false), /* b */ 1.0),
                            new Pair<>(column(/* medal */ true), /* b */ null));
                    assertEquals(nullScoresAreBetter ? 1 : -1, compare(scored, missing, nullScoresAreBetter));
                    assertEquals(nullScoresAreBetter ? -1 : 1, compare(missing, scored, nullScoresAreBetter));
                    assertEquals(/* expected */ 0, compare(missing, Collections.emptyList(), nullScoresAreBetter));
                }));
    }

    private RaceColumn column(final boolean medal) {
        final RaceColumn result = mock(RaceColumn.class);
        when(result.isMedalRace()).thenReturn(medal);
        return result;
    }

    private int compare(final List<Pair<RaceColumn, Double>> a, final List<Pair<RaceColumn, Double>> b,
            final boolean nullScoresAreBetter) {
        final int result = compareIterables(a, b, nullScoresAreBetter);
        assertEquals(result, compareIterables(a::iterator, b::iterator, nullScoresAreBetter),
                "Non-list evidence must retain the last scored Medal result");
        return result;
    }

    private int compareIterables(final Iterable<Pair<RaceColumn, Double>> a, final Iterable<Pair<RaceColumn, Double>> b,
            final boolean nullScoresAreBetter) {
        return Integer.signum(new LowPointFirstToWinTwoRaces().compareByLastMedalRacesCriteria(
                /* o1 */ null, a, /* o2 */ null, b, nullScoresAreBetter, /* leaderboard */ null,
                Collections.emptyList(), /* totalPointsSupplier */ null, /* cache */ null, /* timePoint */ null,
                /* zeroBasedIndexOfLastMedalSeriesInWhichBothScored */ -1,
                /* numberOfMedalRacesWonO1 */ 0, /* numberOfMedalRacesWonO2 */ 0));
    }
}
