package com.sap.sailing.domain.test;

import static com.sap.sailing.domain.leaderboard.impl.DefaultLeaderboardRankingRules.AUTHORITATIVE_FLEETS;
import static com.sap.sailing.domain.leaderboard.impl.DefaultLeaderboardRankingRules.STABLE_DISPLAY_ORDER;
import static com.sap.sailing.domain.leaderboard.impl.DefaultLeaderboardRankingRules.TOTAL_POINTS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;
import java.util.function.Function;

import org.junit.jupiter.api.Test;
import org.mockito.invocation.InvocationOnMock;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.Fleet;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.leaderboard.FlexibleLeaderboard;
import com.sap.sailing.domain.leaderboard.Leaderboard;
import com.sap.sailing.domain.leaderboard.LeaderboardRankComparison;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingRule;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingPolicy;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingPolicyContext;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingRuleContext;
import com.sap.sailing.domain.leaderboard.ScoringScheme;
import com.sap.sailing.domain.leaderboard.impl.AbstractLowPoint;
import com.sap.sailing.domain.leaderboard.impl.FlexibleLeaderboardImpl;
import com.sap.sailing.domain.leaderboard.impl.LeaderboardTotalRankComparator;
import com.sap.sailing.domain.leaderboard.impl.LowPoint;
import com.sap.sailing.domain.leaderboard.impl.LowPointA82Only;
import com.sap.sailing.domain.leaderboard.impl.ThresholdBasedResultDiscardingRuleImpl;
import com.sap.sailing.domain.test.mock.MockedTrackedRaceWithStartTimeAndRanks;
import com.sap.sailing.domain.tracking.WindLegTypeAndLegBearingAndORCPerformanceCurveCache;
import com.sap.sse.common.TimePoint;
import com.sap.sse.common.Util;
import com.sap.sse.common.impl.MillisecondsTimePoint;

/**
 * Exercises the ranking extension API from the separate domain-test bundle. The custom rule uses
 * only public context/evidence types and is inserted between standard decisions by an explicitly
 * opted-in scheme. Actual flexible leaderboards verify complete rankings as well as pair decisions.
 * Other cases cover early fleet termination, immutable views, lazy dependencies and legacy fallback.
 */
class ExtensibleRankingPolicyTest extends LeaderboardScoringAndRankingTestBase {
    private static final TimePoint START = new MillisecondsTimePoint(/* millis */ 1000);
    private static final TimePoint AFTER = new MillisecondsTimePoint(/* millis */ 2000);

    /** A parameterized algorithm owned by this bundle, with no calculation-implementation dependency. */
    private static class ColumnRule implements LeaderboardRankingRule {
        private final RaceColumn column;

        ColumnRule(final RaceColumn column) {
            this.column = column;
        }

        @Override
        public int compare(final LeaderboardRankingRuleContext context, final LeaderboardRankComparison comparison) {
            return context.getScoringScheme().getScoreComparator(context.isNullScoresAreBetter()).compare(
                    context.getTotalPoints(comparison.getO1(), column), context.getTotalPoints(comparison.getO2(), column));
        }
    }

    /** Explicitly supplies a policy; inherited preset identity alone does not determine execution. */
    private static class ExternalScheme extends AbstractLowPoint {
        private static final long serialVersionUID = 2709501846552847818L;
        private final Function<LeaderboardRankingPolicyContext, LeaderboardRankingPolicy> factory;
        private final AtomicInteger resolutions = new AtomicInteger();
        private final AtomicInteger openingCalculations = new AtomicInteger();

        ExternalScheme(final Function<LeaderboardRankingPolicyContext, LeaderboardRankingPolicy> factory) {
            this.factory = factory;
        }

        @Override
        public Optional<LeaderboardRankingPolicy> getLeaderboardRankingPolicy(final LeaderboardRankingPolicyContext context) {
            resolutions.incrementAndGet();
            return Optional.of(factory.apply(context));
        }

        @Override
        public int compareByNumberOfRacesScored(final int numberOfScores1, final int numberOfScores2) {
            throw new AssertionError("Explicit composition must bypass legacy ranking callbacks");
        }

        @Override
        public LeaderboardTotalRankComparator getOpeningSeriesRankComparator(final Iterable<RaceColumn> columns,
                final boolean nullScoresAreBetter, final TimePoint timePoint, final Leaderboard leaderboard,
                final BiFunction<Competitor, RaceColumn, Double> totalPointsSupplier,
                final WindLegTypeAndLegBearingAndORCPerformanceCurveCache cache) {
            openingCalculations.incrementAndGet();
            // A separate ordinary source policy avoids recursively requesting this policy's unfinished result.
            return new LowPoint().getOpeningSeriesRankComparator(columns, nullScoresAreBetter, timePoint,
                    leaderboard, totalPointsSupplier, cache);
        }
    }

    @Test
    void customAlgorithmUsesScopeParametersAndRunsAtItsDeclaredPosition() throws Exception {
        assertTrue(LeaderboardTotalRankComparator.class.desiredAssertionStatus(), "Run with -ea");
        final List<Competitor> competitors = createCompetitors(/* numberOfCompetitors */ 2);
        final ExternalScheme scheme = new ExternalScheme((final LeaderboardRankingPolicyContext context) -> {
            assertSame(AFTER, context.getTimePoint());
            assertFalse(context.isNullScoresAreBetter());
            assertTrue(context.getLeaderboard() instanceof FlexibleLeaderboard);
            final RaceColumn selected = context.getRaceColumns().get(context.getRaceColumns().size() - 1);
            return new LeaderboardRankingPolicy(Arrays.asList(AUTHORITATIVE_FLEETS, TOTAL_POINTS,
                    new ColumnRule(selected), STABLE_DISPLAY_ORDER));
        });
        final FlexibleLeaderboard leaderboard = flexible(scheme, competitors, new double[][] { { 1, 3 }, { 3, 1 } });
        final List<RaceColumn> columns = Util.asList(leaderboard.getRaceColumns());
        final LeaderboardTotalRankComparator complete = comparator(leaderboard, columns);
        assertEquals(/* expected */ 1, scheme.resolutions.get());
        assertTrue(complete.compare(competitors.get(/* index */ 0), competitors.get(/* index */ 1)) > 0);
        assertTrue(complete.compare(competitors.get(/* index */ 1), competitors.get(/* index */ 0)) < 0);
        assertEquals(/* expected */ 1, scheme.resolutions.get(), "Resolve once, not per pair");
        assertEquals(Arrays.asList(competitors.get(/* index */ 1), competitors.get(/* index */ 0)),
                Util.asList(leaderboard.getCompetitorsFromBestToWorst(AFTER)));
        final LeaderboardTotalRankComparator prefix = comparator(leaderboard, columns.subList(/* fromIndex */ 0, /* toIndex */ 1));
        assertTrue(prefix.compare(competitors.get(/* index */ 0), competitors.get(/* index */ 1)) < 0);
        assertEquals(/* expected */ 0, scheme.openingCalculations.get());
    }

    @Test
    void policyAndResolutionScopeDefensivelyOwnTheirSequences() throws Exception {
        final AtomicInteger calls = new AtomicInteger();
        final LeaderboardRankingRule decision = (final LeaderboardRankingRuleContext context, final LeaderboardRankComparison comparison) -> {
            calls.incrementAndGet();
            return comparison.getO1().getName().compareTo(comparison.getO2().getName());
        };
        final List<LeaderboardRankingRule> rules = new ArrayList<>(Arrays.asList(AUTHORITATIVE_FLEETS, decision));
        final LeaderboardRankingPolicy policy = new LeaderboardRankingPolicy(rules);
        rules.clear();
        assertEquals(/* expected */ 2, policy.getRules().size());
        assertThrows(UnsupportedOperationException.class, () -> policy.getRules().clear());
        final List<Competitor> competitors = createCompetitors(/* numberOfCompetitors */ 2);
        final FlexibleLeaderboard leaderboard = flexible(new ExternalScheme((final LeaderboardRankingPolicyContext context) -> policy), competitors,
                new double[][] { { 1 }, { 2 } });
        final List<RaceColumn> selected = Util.asList(leaderboard.getRaceColumns());
        final LeaderboardRankingPolicyContext context = new LeaderboardRankingPolicyContext(leaderboard, selected, AFTER, /* nullScoresAreBetter */ false);
        selected.clear();
        assertEquals(/* expected */ 1, context.getRaceColumns().size());
        assertThrows(UnsupportedOperationException.class, () -> context.getRaceColumns().clear());
        comparator(leaderboard, context.getRaceColumns()).compare(competitors.get(/* index */ 0), competitors.get(/* index */ 1));
        assertEquals(/* expected */ 1, calls.get());
    }

    @Test
    void contextViewsAreReadOnlyAndOpeningResultIsLazyPerCalculation() throws Exception {
        final List<Competitor> competitors = createCompetitors(/* numberOfCompetitors */ 2);
        final ExternalScheme scheme = new ExternalScheme((final LeaderboardRankingPolicyContext context) -> new LeaderboardRankingPolicy(Arrays.asList(AUTHORITATIVE_FLEETS,
                (final LeaderboardRankingRuleContext runtime, final LeaderboardRankComparison comparison) -> {
                    assertSame(context.getLeaderboard(), runtime.getCapturedLeaderboard());
                    assertSame(runtime.getCapturedLeaderboard(), runtime.getLeaderboard());
                    assertEquals(context.getRaceColumns(), runtime.getRaceColumns());
                    assertEquals(runtime.getTotalPoints(comparison.getO1(), runtime.getRaceColumns().get(/* index */ 0)),
                            runtime.getNetPoints(comparison.getO1(), runtime.getRaceColumns().get(/* index */ 0)));
                    assertThrows(UnsupportedOperationException.class, () -> runtime.getRaceColumns().clear());
                    assertThrows(UnsupportedOperationException.class, () -> runtime.getDiscardedRaceColumns(comparison.getO1()).clear());
                    final Map<Competitor, Integer> opening = runtime.getOpeningSeriesRanks();
                    assertThrows(UnsupportedOperationException.class, opening::clear);
                    return Integer.compare(opening.get(comparison.getO1()), opening.get(comparison.getO2()));
                })));
        final FlexibleLeaderboard leaderboard = flexible(scheme, competitors, new double[][] { { 1 }, { 2 } });
        final LeaderboardTotalRankComparator comparator = comparator(leaderboard, leaderboard.getRaceColumns());
        assertEquals(/* expected */ 0, scheme.openingCalculations.get());
        assertTrue(comparator.compare(competitors.get(/* index */ 0), competitors.get(/* index */ 1)) < 0);
        assertTrue(comparator.compare(competitors.get(/* index */ 1), competitors.get(/* index */ 0)) > 0);
        assertEquals(/* expected */ 1, scheme.openingCalculations.get());
        final LeaderboardTotalRankComparator fresh = comparator(leaderboard, leaderboard.getRaceColumns());
        assertEquals(/* expected */ 1, scheme.openingCalculations.get());
        assertTrue(fresh.compare(competitors.get(/* index */ 0), competitors.get(/* index */ 1)) < 0);
        assertEquals(/* expected */ 2, scheme.openingCalculations.get());
    }

    @Test
    void invalidPreparationOrderIsRejectedBeforeExecution() {
        final LeaderboardRankingRule custom = (final LeaderboardRankingRuleContext context, final LeaderboardRankComparison comparison) -> 0;
        assertThrows(IllegalArgumentException.class, () -> new LeaderboardRankingPolicy(Collections.emptyList()));
        assertThrows(IllegalArgumentException.class, () -> new LeaderboardRankingPolicy(Arrays.asList(custom, AUTHORITATIVE_FLEETS)));
        assertThrows(IllegalArgumentException.class,
                () -> new LeaderboardRankingPolicy(Arrays.asList(AUTHORITATIVE_FLEETS, STABLE_DISPLAY_ORDER, custom)));
        assertThrows(NullPointerException.class,
                () -> new LeaderboardRankingPolicy(Arrays.asList(AUTHORITATIVE_FLEETS, /* rule */ null)));
    }

    @Test
    void decisiveCustomRuleShortCircuitsAndExceptionsPropagate() throws Exception {
        final List<Competitor> competitors = createCompetitors(/* numberOfCompetitors */ 2);
        final IllegalStateException failure = new IllegalStateException("custom rule failed");
        final LeaderboardRankingRule failing = (final LeaderboardRankingRuleContext context, final LeaderboardRankComparison comparison) -> { throw failure; };
        final ExternalScheme decisive = new ExternalScheme((final LeaderboardRankingPolicyContext context) -> new LeaderboardRankingPolicy(Arrays.asList(AUTHORITATIVE_FLEETS,
                (final LeaderboardRankingRuleContext runtime, final LeaderboardRankComparison comparison) -> -17, failing)));
        final FlexibleLeaderboard leaderboard = flexible(decisive, competitors, new double[][] { { 1 }, { 1 } });
        assertEquals(/* expected */ -17, comparator(leaderboard, leaderboard.getRaceColumns())
                .compare(competitors.get(/* index */ 0), competitors.get(/* index */ 1)));
        final ExternalScheme undecided = new ExternalScheme((final LeaderboardRankingPolicyContext context) -> new LeaderboardRankingPolicy(Arrays.asList(AUTHORITATIVE_FLEETS,
                (final LeaderboardRankingRuleContext runtime, final LeaderboardRankComparison comparison) -> 0, failing)));
        final LeaderboardTotalRankComparator failingComparator = new LeaderboardTotalRankComparator(leaderboard, AFTER,
                undecided, /* nullScoresAreBetter */ false, leaderboard.getRaceColumns(), /* cache */ null);
        assertSame(failure, assertThrows(IllegalStateException.class,
                () -> failingComparator.compare(competitors.get(/* index */ 0), competitors.get(/* index */ 1))));
    }

    @Test
    void abstractBaseSubclassRetainsItsLegacyCallback() throws Exception {
        final AtomicInteger calls = new AtomicInteger();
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
        final List<Competitor> competitors = createCompetitors(/* numberOfCompetitors */ 2);
        final FlexibleLeaderboard leaderboard = flexible(specialized, competitors, new double[][] { { 1 }, { 2 } });
        assertTrue(comparator(leaderboard, leaderboard.getRaceColumns())
                .compare(competitors.get(/* index */ 0), competitors.get(/* index */ 1)) > 0);
        assertEquals(/* expected */ 1, calls.get());
    }

    /** Inheritance preserves a concrete preset's policy; an override can deliberately select legacy callbacks. */
    @Test
    void concretePresetSubclassInheritsPolicyUnlessItExplicitlyOptsOut() throws Exception {
        for (final boolean optOut : new boolean[] { false, true }) {
            final AtomicInteger calls = new AtomicInteger();
            final LowPointA82Only specialized = mock(LowPointA82Only.class, (final InvocationOnMock invocation) -> {
                final Object result;
                if (optOut && invocation.getMethod().getName().equals("getLeaderboardRankingPolicy")) {
                    result = Optional.empty();
                } else if (invocation.getMethod().getName().equals("compareByNumberOfRacesScored")) {
                    calls.incrementAndGet();
                    result = 1;
                } else {
                    result = invocation.callRealMethod();
                }
                return result;
            });
            final List<Competitor> competitors = createCompetitors(/* numberOfCompetitors */ 2);
            final FlexibleLeaderboard leaderboard = flexible(specialized, competitors, new double[][] { { 1 }, { 2 } });
            final int comparison = comparator(leaderboard, leaderboard.getRaceColumns())
                    .compare(competitors.get(/* index */ 0), competitors.get(/* index */ 1));
            assertEquals(optOut ? 1 : -1, Integer.signum(comparison));
            assertEquals(optOut ? 1 : 0, calls.get());
        }
    }

    @Test
    void earlyFleetDecisionNeverInvokesCustomRuleOnIncompleteEvidence() {
        final List<Competitor> competitors = createCompetitors(/* numberOfCompetitors */ 2);
        final Leaderboard leaderboard = mock(Leaderboard.class);
        final RaceColumn column = mock(RaceColumn.class);
        final RaceColumn later = mock(RaceColumn.class, (final InvocationOnMock invocation) -> {
            throw new AssertionError("Later column must not be processed for this pair");
        });
        final Fleet gold = mock(Fleet.class);
        final Fleet silver = mock(Fleet.class);
        when(gold.compareTo(silver)).thenReturn(/* value */ -1);
        when(silver.compareTo(gold)).thenReturn(/* value */ 1);
        when(column.isTotalOrderDefinedByFleet()).thenReturn(/* value */ true);
        when(column.getFleets()).thenAnswer((final InvocationOnMock invocation) -> Arrays.asList(gold, silver));
        final ExternalScheme scheme = new ExternalScheme((final LeaderboardRankingPolicyContext context) -> new LeaderboardRankingPolicy(Arrays.asList(AUTHORITATIVE_FLEETS,
                (final LeaderboardRankingRuleContext runtime, final LeaderboardRankComparison comparison) -> { throw new AssertionError("Custom rule must not see incomplete evidence"); })));
        when(leaderboard.getCompetitors()).thenReturn(competitors);
        when(leaderboard.getScoringScheme()).thenReturn(scheme);
        when(leaderboard.getResultDiscardingRule()).thenReturn(new ThresholdBasedResultDiscardingRuleImpl(new int[0]));
        when(leaderboard.getAllCompetitors(column, gold)).thenReturn(Collections.singletonList(competitors.get(/* index */ 0)));
        when(leaderboard.getAllCompetitors(column, silver)).thenReturn(Collections.singletonList(competitors.get(/* index */ 1)));
        final LeaderboardTotalRankComparator comparator = new LeaderboardTotalRankComparator(leaderboard, AFTER, scheme,
                /* nullScoresAreBetter */ false, Arrays.asList(column, later), (final Competitor competitor, final RaceColumn raceColumn) -> 1.0, /* cache */ null);
        assertEquals(/* expected */ -1, comparator.compare(competitors.get(/* index */ 0), competitors.get(/* index */ 1)));
        assertEquals(/* expected */ 1, comparator.compare(competitors.get(/* index */ 1), competitors.get(/* index */ 0)));
    }

    private FlexibleLeaderboard flexible(final ScoringScheme scheme, final List<Competitor> competitors,
            final double[][] scores) throws Exception {
        final FlexibleLeaderboard leaderboard = new FlexibleLeaderboardImpl("Extensible ranking",
                new ThresholdBasedResultDiscardingRuleImpl(new int[0]), scheme, /* courseArea */ null);
        for (int index = 0; index < scores[0].length; index++) {
            final RaceColumn column = leaderboard.addRace(new MockedTrackedRaceWithStartTimeAndRanks(START, competitors),
                    "R" + index, /* medalRace */ false);
            for (int row = 0; row < competitors.size(); row++) {
                leaderboard.getScoreCorrection().correctScore(competitors.get(row), column, scores[row][index]);
            }
        }
        return leaderboard;
    }

    private LeaderboardTotalRankComparator comparator(final Leaderboard leaderboard, final Iterable<RaceColumn> columns) {
        return new LeaderboardTotalRankComparator(leaderboard, AFTER, leaderboard.getScoringScheme(),
                /* nullScoresAreBetter */ false, columns, /* cache */ null);
    }
}
