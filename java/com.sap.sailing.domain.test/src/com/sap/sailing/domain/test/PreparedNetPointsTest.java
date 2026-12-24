package com.sap.sailing.domain.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.CompetitorWithBoat;
import com.sap.sailing.domain.base.DomainFactory;
import com.sap.sailing.domain.base.Fleet;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.base.Series;
import com.sap.sailing.domain.base.impl.FleetImpl;
import com.sap.sailing.domain.base.impl.RegattaImpl;
import com.sap.sailing.domain.base.impl.SeriesImpl;
import com.sap.sailing.domain.common.CompetitorRegistrationType;
import com.sap.sailing.domain.common.dto.LeaderboardDTO;
import com.sap.sailing.domain.common.dto.LeaderboardRowDTO;
import com.sap.sailing.domain.leaderboard.ScoringScheme;
import com.sap.sailing.domain.leaderboard.impl.AbstractLowPoint;
import com.sap.sailing.domain.leaderboard.impl.AbstractLowPointFirstToWinThreeRaces;
import com.sap.sailing.domain.leaderboard.impl.AbstractSimpleLeaderboardImpl;
import com.sap.sailing.domain.leaderboard.impl.FlexibleLeaderboardImpl;
import com.sap.sailing.domain.leaderboard.impl.LowPoint2026OlympicKiteAndIQFoil;
import com.sap.sailing.domain.leaderboard.impl.LowPointFirstToWinThreeRaces;
import com.sap.sailing.domain.leaderboard.impl.LowPointFirstToWinThreeRacesA82Only;
import com.sap.sailing.domain.leaderboard.impl.RegattaLeaderboardImpl;
import com.sap.sailing.domain.leaderboard.impl.ThresholdBasedResultDiscardingRuleImpl;
import com.sap.sailing.domain.ranking.OneDesignRankingMetric;
import com.sap.sse.common.TimePoint;
import com.sap.sse.common.Util;
import com.sap.sse.common.impl.MillisecondsTimePoint;

/**
 * Checks the viewer and asynchronous race-prefix totals against the retained single-competitor
 * callbacks. Fractional carry entries, absent scores, resets, Qualification discards and an epsilon
 * winner correction exercise the distinction between displayed race points and displayed win totals.
 */
class PreparedNetPointsTest {
    private static final TimePoint TIME = new MillisecondsTimePoint(/* millis */ 2000);

    /** A leaderboard with independent display totals explicitly retains both virtual total callbacks. */
    private static class CallbackTotalsLeaderboard extends FlexibleLeaderboardImpl {
        private static final long serialVersionUID = 2217372351158436112L;

        CallbackTotalsLeaderboard() {
            super("Overridden display", new ThresholdBasedResultDiscardingRuleImpl(new int[0]),
                    new LowPointFirstToWinThreeRaces(), /* courseArea */ null);
        }

        @Override
        protected Optional<Function<Competitor, Double>> prepareSimpleNetPoints(final Iterable<RaceColumn> columns,
                final TimePoint timePoint) {
            return Optional.empty();
        }

        @Override
        public Double getNetPoints(final Competitor competitor, final TimePoint timePoint) {
            return 123.5;
        }

        @Override
        public Double getNetPoints(final Competitor competitor, final Iterable<RaceColumn> columns, final TimePoint timePoint) {
            return 456.5;
        }
    }

    @TestFactory
    Stream<DynamicTest> regattaDisplayAndPrefixesRetainCarriesAndRefreshAfterCorrections() {
        return Stream.of(new LowPointFirstToWinThreeRaces(), new LowPointFirstToWinThreeRacesA82Only(),
                new LowPoint2026OlympicKiteAndIQFoil()).flatMap((final ScoringScheme preset) -> Stream.of(preset, spy(preset))
                        .map((final ScoringScheme scheme) -> DynamicTest.dynamicTest(scheme.getType().name()
                                + (scheme == preset ? " preset" : " subclass"), () -> {
                    final Series qualification = series("Qualification", /* medal */ false, "Q1", "Q2");
                    qualification.setResultDiscardingRule(new ThresholdBasedResultDiscardingRuleImpl(new int[] { 2 }));
                    final Series finals = series("Final", /* medal */ true, "Carry", "F1", "F2");
                    finals.setFirstColumnIsNonDiscardableCarryForward(true);
                    finals.setStartsWithZeroScore(true);
                    final RegattaImpl regatta = new RegattaImpl("Prepared display " + scheme.getType(),
                            DomainFactory.INSTANCE.getOrCreateBoatClass("Kite", /* typicallyStartsUpwind */ true),
                            /* canBoatsOfCompetitorsChangePerRace */ false, CompetitorRegistrationType.CLOSED,
                            /* startDate */ null, /* endDate */ null,
                            Arrays.asList(qualification, series("Quarterfinal", /* medal */ true, "QF"),
                                    series("Semifinal", /* medal */ true, "SF"), finals),
                            /* persistent */ false, scheme, "prepared-display", /* courseArea */ null,
                            OneDesignRankingMetric::new, /* registrationLinkSecret */ null);
                    verifyDisplay(new RegattaLeaderboardImpl(regatta,
                            new ThresholdBasedResultDiscardingRuleImpl(new int[0])), /* carryValue */ 0.5);
                })));
    }

    @Test
    void flexibleOlympicDisplayUsesPresetBoundCarryAndStageReset() throws Exception {
        final FlexibleLeaderboardImpl leaderboard = new FlexibleLeaderboardImpl("Flexible prepared display",
                new ThresholdBasedResultDiscardingRuleImpl(new int[] { 2 }), new LowPoint2026OlympicKiteAndIQFoil(),
                /* courseArea */ null);
        for (final String name : Arrays.asList("Q1", "Q2", "QF", "SF", "Carry", "F1", "F2")) {
            leaderboard.addRaceColumn(name, /* medalRace */ !name.equals("Q1") && !name.equals("Q2"));
        }
        verifyDisplay(leaderboard, /* carryValue */ 0.5);
    }

    private void verifyDisplay(final AbstractSimpleLeaderboardImpl leaderboard, final double carryValue) throws Exception {
        final List<Competitor> sailors = LeaderboardScoringAndRankingTestBase.createCompetitors(/* numberOfCompetitorsToCreate */ 4);
        for (final RaceColumn column : leaderboard.getRaceColumns()) {
            final Fleet fleet = Util.first(column.getFleets());
            column.enableCompetitorRegistrationOnRaceLog(fleet);
            for (final Competitor sailor : sailors) {
                column.registerCompetitor((CompetitorWithBoat) sailor, fleet);
            }
        }
        final RaceColumn carry = leaderboard.getRaceColumnByName("Carry");
        final RaceColumn first = leaderboard.getRaceColumnByName("F1");
        for (int index = 0; index < sailors.size(); index++) {
            leaderboard.getScoreCorrection().correctScore(sailors.get(index), leaderboard.getRaceColumnByName("Q1"), index + 1.0);
            leaderboard.getScoreCorrection().correctScore(sailors.get(index), leaderboard.getRaceColumnByName("Q2"), index + 2.0);
            leaderboard.getScoreCorrection().correctScore(sailors.get(index), carry, carryValue);
            leaderboard.getScoreCorrection().correctScore(sailors.get(index), first, index + 1.0);
        }
        assertPaths(leaderboard, sailors);
        assertEquals(carryValue + 1, leaderboard.getNetPoints(sailors.get(/* index */ 0), TIME));
        final Function<Competitor, Double> earlier = leaderboard.getScoringScheme()
                .prepareNetPoints(leaderboard, leaderboard.getRaceColumns(), TIME).get();
        leaderboard.getScoreCorrection().correctScore(sailors.get(/* index */ 1), first, /* correctedScore */ 0.99999);
        assertPaths(leaderboard, sailors);
        assertEquals(carryValue + 1, leaderboard.getNetPoints(sailors.get(/* index */ 1), TIME));
        assertEquals(carryValue, earlier.apply(sailors.get(/* index */ 1)).doubleValue());
        leaderboard.getScoreCorrection().uncorrectScore(sailors.get(/* index */ 1), first);
        leaderboard.getScoreCorrection().uncorrectScore(sailors.get(/* index */ 1), carry);
        assertPaths(leaderboard, sailors);
    }

    private void assertPaths(final AbstractSimpleLeaderboardImpl leaderboard, final List<Competitor> sailors) throws Exception {
        final Map<RaceColumn, Map<Competitor, Double>> prefixes = leaderboard.getNetPointsSumAfterRaceColumn(TIME);
        final List<RaceColumn> prefix = new ArrayList<>();
        for (final RaceColumn column : leaderboard.getRaceColumns()) {
            prefix.add(column);
            for (final Competitor sailor : sailors) {
                assertEquals(leaderboard.getScoringScheme().getNetPoints(leaderboard, sailor, prefix, TIME),
                        prefixes.get(column).get(sailor).doubleValue(), column.getName() + " / " + sailor.getName());
            }
        }
        final LeaderboardDTO dto = leaderboard.getLeaderboardDTO(TIME, Collections.emptySet(),
                /* addOverallDetails */ false, /* trackedRegattaRegistry */ null, DomainFactory.INSTANCE,
                /* fillTotalPointsUncorrected */ false);
        assertEquals(sailors.size(), dto.rows.size());
        for (final LeaderboardRowDTO row : dto.rows.values()) {
            final Competitor sailor = sailors.stream().filter(candidate -> candidate.getName().equals(row.competitor.getName())).findFirst().get();
            assertEquals(leaderboard.getNetPoints(sailor, TIME), row.netPoints.doubleValue(), sailor.getName());
            for (final RaceColumn column : leaderboard.getRaceColumns()) {
                assertEquals(leaderboard.getTotalPoints(sailor, column, TIME), row.fieldsByRaceColumnName.get(column.getName()).totalPoints);
            }
        }
    }

    @Test
    void abstractScoringBasesRetainPolicyAndPreparationDefaults() {
        for (final ScoringScheme scheme : Arrays.asList(mock(AbstractLowPoint.class, CALLS_REAL_METHODS),
                mock(AbstractLowPointFirstToWinThreeRaces.class, CALLS_REAL_METHODS))) {
            assertFalse(scheme.getLeaderboardRankingPolicy(/* context */ null).isPresent());
            assertFalse(scheme.prepareWinCounts(/* leaderboard */ null, /* column */ null, TIME,
                    /* points */ null, /* cache */ null).isPresent());
            assertFalse(scheme.prepareNetPoints(/* leaderboard */ null, Collections.emptyList(), TIME).isPresent());
        }
    }

    @Test
    void leaderboardSubclassExplicitlyRetainsItsViewerAndPrefixTotalOverrides() throws Exception {
        final FlexibleLeaderboardImpl leaderboard = new CallbackTotalsLeaderboard();
        final RaceColumn column = leaderboard.addRaceColumn("Q1", /* medalRace */ false);
        final Competitor sailor = LeaderboardScoringAndRankingTestBase.createCompetitors(/* numberOfCompetitorsToCreate */ 1)
                .get(/* index */ 0);
        final Fleet fleet = Util.first(column.getFleets());
        column.enableCompetitorRegistrationOnRaceLog(fleet);
        column.registerCompetitor((CompetitorWithBoat) sailor, fleet);
        leaderboard.getScoreCorrection().correctScore(sailor, column, /* correctedScore */ 1.0);
        final LeaderboardDTO dto = leaderboard.getLeaderboardDTO(TIME, Collections.emptySet(),
                /* addOverallDetails */ false, /* trackedRegattaRegistry */ null, DomainFactory.INSTANCE,
                /* fillTotalPointsUncorrected */ false);
        assertEquals(/* expected */ 123.5, Util.first(dto.rows.values()).netPoints.doubleValue());
        assertEquals(/* expected */ 456.5, leaderboard.getNetPointsSumAfterRaceColumn(TIME).get(column).get(sailor).doubleValue());
    }

    private Series series(final String name, final boolean medal, final String... columns) {
        final Series result = new SeriesImpl(name, medal, /* isFleetsCanRunInParallel */ false,
                Collections.singletonList(new FleetImpl("Default")), Arrays.asList(columns), /* trackedRegattaRegistry */ null);
        result.setStartsWithZeroScore(medal);
        result.setResultDiscardingRule(new ThresholdBasedResultDiscardingRuleImpl(new int[0]));
        return result;
    }
}
