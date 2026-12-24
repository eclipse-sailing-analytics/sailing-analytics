package com.sap.sailing.domain.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.mockito.invocation.InvocationOnMock;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.DomainFactory;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.base.RaceColumnInSeries;
import com.sap.sailing.domain.base.Regatta;
import com.sap.sailing.domain.base.Series;
import com.sap.sailing.domain.common.ScoringSchemeType;
import com.sap.sailing.domain.leaderboard.FlexibleLeaderboard;
import com.sap.sailing.domain.leaderboard.Leaderboard;
import com.sap.sailing.domain.leaderboard.RegattaLeaderboard;
import com.sap.sailing.domain.leaderboard.ScoringScheme;
import com.sap.sailing.domain.leaderboard.impl.FlexibleLeaderboardImpl;
import com.sap.sailing.domain.leaderboard.impl.LeaderboardTotalRankComparator;
import com.sap.sailing.domain.leaderboard.impl.LowPoint;
import com.sap.sailing.domain.leaderboard.impl.AbstractLowPoint;
import com.sap.sailing.domain.leaderboard.impl.LowPointA82Only;
import com.sap.sailing.domain.leaderboard.impl.ThresholdBasedResultDiscardingRuleImpl;
import com.sap.sailing.domain.test.mock.MockedTrackedRaceWithStartTimeAndRanks;
import com.sap.sse.common.TimePoint;
import com.sap.sse.common.Util;
import com.sap.sse.common.impl.MillisecondsTimePoint;

/**
 * Sporting and compatibility checks for the ordinary LowPoint ranking compositions. Fixed examples
 * distinguish Medal A8.1, overall A8.1 and A8.2. Deterministic differential cases compare every ordered
 * competitor pair with a callback-based legacy calculation, using actual flexible/regatta leaderboards,
 * authoritative discard rules and explicitly supplied scores. The callback adapter reports the same
 * preset but explicitly declines composition, so it exercises the callback fallback independently
 * of the ordinary scheme's policy provider.
 */
class LowPointRankingCompositionTest extends LeaderboardScoringAndRankingTestBase {
    private static final TimePoint START = new MillisecondsTimePoint(/* millis */ 1000);
    private static final TimePoint AFTER = new MillisecondsTimePoint(/* millis */ 2000);

    @BeforeAll
    static void requireAssertions() {
        assertTrue(LeaderboardTotalRankComparator.class.desiredAssertionStatus(), "Run with -ea");
    }

    /** Medal best scores must precede an opposing overall best-score decision; A8.2-only omits both. */
    @TestFactory
    Stream<DynamicTest> multiMedalTiesUseTheConfiguredScopes() {
        return presets().map((final ScoringScheme scheme) -> DynamicTest.dynamicTest(scheme.getType().name(), () -> {
            final List<Competitor> competitors = createCompetitors(/* numberOfCompetitors */ 2);
            final FlexibleLeaderboard leaderboard = flexible(scheme, new int[0]);
            final double[][] scores = { { 3, 3, 2, 5 }, { 1, 5, 4, 4 } };
            for (int index = 0; index < 4; index++) {
                final RaceColumn column = leaderboard.addRace(new MockedTrackedRaceWithStartTimeAndRanks(START, competitors),
                        "R" + index, /* medalRace */ index >= 2);
                column.setFactor(index == 2 ? 0.5 : 1.0);
                for (int row = 0; row < competitors.size(); row++) {
                    leaderboard.getScoreCorrection().correctScore(competitors.get(row), column, scores[row][index]);
                }
            }
            for (final Competitor competitor : competitors) {
                assertEquals(/* expected */ 12.0, leaderboard.getNetPoints(competitor, AFTER), /* delta */ 1e-8);
            }
            final List<Competitor> expected = new ArrayList<>(competitors);
            if (scheme.getType() == ScoringSchemeType.LOW_POINT_A82_ONLY) {
                Collections.reverse(expected);
            }
            assertEquals(expected, Util.asList(leaderboard.getCompetitorsFromBestToWorst(AFTER)));
            assertLegacyPairs(leaderboard, leaderboard.getRaceColumns(),
                    (final Competitor competitor, final RaceColumn column) -> leaderboard.getTotalPoints(competitor, column, AFTER));
        }));
    }

    /** The reusable base retains callbacks even when a subclass inherits the ordinary preset identity. */
    @Test
    void specializedLowPointCallbacksDoNotImplicitlyOptIn() throws Exception {
        final AtomicInteger calls = new AtomicInteger();
        final List<Competitor> competitors = createCompetitors(/* numberOfCompetitors */ 2);
        final FlexibleLeaderboard leaderboard = flexible(new LowPoint(), new int[0]);
        leaderboard.addRace(new MockedTrackedRaceWithStartTimeAndRanks(START, competitors), "R1", /* medalRace */ false);
        // A base subclass, with a deliberately reversed participation decision, stays on the callback path.
        final AbstractLowPoint specialized = mock(AbstractLowPoint.class, (final InvocationOnMock invocation) -> {
            final Object result;
            if (invocation.getMethod().getName().equals("compareByNumberOfRacesScored")) {
                calls.incrementAndGet();
                result = 1;
            } else {
                result = invocation.callRealMethod();
            }
            return result;
        });
        assertEquals(ScoringSchemeType.LOW_POINT, specialized.getType());
        final LeaderboardTotalRankComparator comparator = new LeaderboardTotalRankComparator(leaderboard, AFTER, specialized,
                /* nullScoresAreBetter */ false, leaderboard.getRaceColumns(), /* cache */ null);
        assertTrue(comparator.compare(competitors.get(/* index */ 0), competitors.get(/* index */ 1)) > 0);
        assertEquals(/* expected */ 1, calls.get());
    }

    /**
     * Exercise missing/zero results, factor-zero columns, weighted ties and root discards with reproducible supplied
     * points. Each prefix is a distinct ranking scope and must select discards using that scope, not the whole event.
     */
    @TestFactory
    Stream<DynamicTest> flexibleSuppliedPointsMatchLegacyAcrossPrefixes() {
        return allComposedPresets().flatMap((final ScoringScheme scheme) -> Stream.of(new int[0], new int[] { 3, 5 })
                .map((final int[] thresholds) -> DynamicTest.dynamicTest(scheme.getType() + " / " + Arrays.toString(thresholds), () -> {
            final List<Competitor> competitors = createCompetitors(/* numberOfCompetitors */ 6);
            final FlexibleLeaderboard leaderboard = flexible(scheme, thresholds);
            final List<RaceColumn> columns = new ArrayList<>();
            for (int index = 0; index < 7; index++) {
                final List<Competitor> finishOrder = new ArrayList<>(competitors);
                Collections.rotate(finishOrder, index);
                final RaceColumn column = leaderboard.addRace(new MockedTrackedRaceWithStartTimeAndRanks(START, finishOrder),
                        "R" + index, /* medalRace */ index >= 5);
                column.setFactor(new double[] { 0, 0.5, 1, 2 }[index % 4]);
                columns.add(column);
            }
            final Random random = new Random(/* seed */ 5788);
            for (int scenario = 0; scenario < 20; scenario++) {
                final Double[][] supplied = new Double[competitors.size()][columns.size()];
                for (int row = 0; row < supplied.length; row++) {
                    for (int column = 0; column < columns.size(); column++) {
                        final int value = random.nextInt(/* bound */ 6);
                        supplied[row][column] = value == 5 ? null : (double) value;
                    }
                }
                for (int prefix = 1; prefix <= columns.size(); prefix++) {
                    assertLegacyPairs(leaderboard, columns.subList(/* fromIndex */ 0, prefix),
                            (final Competitor competitor, final RaceColumn column) -> supplied[competitors.indexOf(competitor)][columns.indexOf(column)]);
                }
            }
        })));
    }

    /**
     * A non-null empty Series discard rule activates per-Series mode; unspecified Series must not fall back to
     * the root thresholds. Later Series resets and Medal participation still use their authoritative settings.
     */
    @TestFactory
    Stream<DynamicTest> perSeriesDiscardModeAndDeferredResetMatchLegacy() {
        return allComposedPresets().map((final ScoringScheme scheme) -> DynamicTest.dynamicTest(scheme.getType().name(), () -> {
            final List<Competitor> competitors = createCompetitors(/* numberOfCompetitors */ 3);
            final Regatta regatta = createRegatta(/* qualifying */ 3, new String[] { "Default" }, /* final */ 2,
                    new String[] { "Default" }, /* medal */ true, /* numberOfMedalRaces */ 2, "Composed Series",
                    DomainFactory.INSTANCE.getOrCreateBoatClass("Fixture", /* typicallyStartsUpwind */ true), scheme);
            final RegattaLeaderboard leaderboard = createLeaderboard(regatta, new int[] { 1 });
            final List<RaceColumn> columns = Util.asList(leaderboard.getRaceColumns());
            for (final RaceColumn column : columns) {
                column.setTrackedRace(column.getFleets().iterator().next(),
                        new MockedTrackedRaceWithStartTimeAndRanks(START, competitors));
            }
            final Series qualification = ((RaceColumnInSeries) columns.get(/* index */ 0)).getSeries();
            qualification.setResultDiscardingRule(new ThresholdBasedResultDiscardingRuleImpl(new int[0]));
            final Series finals = ((RaceColumnInSeries) leaderboard.getRaceColumnByName("F1")).getSeries();
            finals.setStartsWithZeroScore(true);
            for (final Competitor competitor : competitors) {
                assertTrue(leaderboard.getResultDiscardingRule().getDiscardedRaceColumns(competitor, leaderboard,
                        columns, AFTER, scheme).isEmpty(), "No Series inherits the root discard threshold");
            }
            for (int scoredFinals = 0; scoredFinals <= competitors.size(); scoredFinals++) {
                final int numberScored = scoredFinals;
                assertLegacyPairs(leaderboard, columns, (final Competitor competitor, final RaceColumn column) -> {
                    final int row = competitors.indexOf(competitor);
                    final Double result;
                    if (columns.indexOf(column) >= 3 && row >= numberScored) {
                        result = null;
                    } else {
                        result = columns.indexOf(column) >= 3 ? (double) row : (double) (3 - row);
                    }
                    return result;
                });
            }
        }));
    }

    private void assertLegacyPairs(final Leaderboard leaderboard, final Iterable<RaceColumn> columns,
            final BiFunction<Competitor, RaceColumn, Double> points) {
        final ScoringScheme scheme = leaderboard.getScoringScheme();
        final ScoringScheme callbacks = mock(ScoringScheme.class, (final InvocationOnMock invocation) ->
                invocation.getMethod().getName().equals("getLeaderboardRankingPolicy") ? Optional.empty()
                        : invocation.getMethod().invoke(scheme, invocation.getArguments()));
        for (final boolean nullScoresAreBetter : new boolean[] { false, true }) {
            final LeaderboardTotalRankComparator composed = new LeaderboardTotalRankComparator(leaderboard, AFTER, scheme,
                    nullScoresAreBetter, columns, points, /* cache */ null);
            final LeaderboardTotalRankComparator legacy = new LeaderboardTotalRankComparator(leaderboard, AFTER, callbacks,
                    nullScoresAreBetter, columns, points, /* cache */ null);
            for (final Competitor first : leaderboard.getCompetitors()) {
                for (final Competitor second : leaderboard.getCompetitors()) {
                    assertEquals(Integer.signum(legacy.compare(first, second)), Integer.signum(composed.compare(first, second)),
                            () -> scheme.getType() + " / " + first.getName() + " / " + second.getName());
                }
            }
        }
    }

    private Stream<ScoringScheme> presets() {
        return Stream.of(new LowPoint(), new LowPointA82Only());
    }

    /** The same callback differential now also guards every migrated win-based and promotion preset. */
    private Stream<ScoringScheme> allComposedPresets() {
        return Stream.concat(presets(), Stream.of(
                ScoringSchemeType.LOW_POINT_FIRST_TO_WIN_TWO_RACES,
                ScoringSchemeType.LOW_POINT_FIRST_TO_WIN_THREE_RACES,
                ScoringSchemeType.LOW_POINT_FIRST_TO_WIN_THREE_RACES_A82_ONLY,
                ScoringSchemeType.LOW_POINT_WITH_ELIMINATING_MEDAL_SERIES_PROMOTING_ONE_TO_FINAL_AND_TWO_TO_SEMIFINAL,
                ScoringSchemeType.LOW_POINT_WITH_ELIMINATING_MEDAL_SERIES_PROMOTING_TWO_TO_FINAL_AND_TWO_TO_SEMIFINAL)
                .map(DomainFactory.INSTANCE::createScoringScheme));
    }

    private FlexibleLeaderboard flexible(final ScoringScheme scheme, final int[] thresholds) {
        return new FlexibleLeaderboardImpl("Composed ranking", new ThresholdBasedResultDiscardingRuleImpl(thresholds),
                scheme, /* courseArea */ null);
    }
}
