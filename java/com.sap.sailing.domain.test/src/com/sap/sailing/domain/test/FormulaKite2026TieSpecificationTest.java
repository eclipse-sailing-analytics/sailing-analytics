package com.sap.sailing.domain.test;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.spy;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.CompetitorWithBoat;
import com.sap.sailing.domain.base.DomainFactory;
import com.sap.sailing.domain.base.Fleet;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.base.RaceColumnInSeries;
import com.sap.sailing.domain.base.Regatta;
import com.sap.sailing.domain.base.Series;
import com.sap.sailing.domain.base.impl.FleetImpl;
import com.sap.sailing.domain.base.impl.RaceColumnInSeriesImpl;
import com.sap.sailing.domain.base.impl.RegattaImpl;
import com.sap.sailing.domain.base.impl.SeriesImpl;
import com.sap.sailing.domain.common.CompetitorRegistrationType;
import com.sap.sailing.domain.common.MaxPointsReason;
import com.sap.sailing.domain.common.ScoringSchemeType;
import com.sap.sailing.domain.common.dto.LeaderboardDTO;
import com.sap.sailing.domain.common.dto.LeaderboardEntryDTO;
import com.sap.sailing.domain.common.dto.LeaderboardRowDTO;
import com.sap.sailing.domain.common.racelog.tracking.CompetitorRegistrationOnRaceLogDisabledException;
import com.sap.sailing.domain.leaderboard.FlexibleLeaderboard;
import com.sap.sailing.domain.leaderboard.Leaderboard;
import com.sap.sailing.domain.leaderboard.RegattaLeaderboard;
import com.sap.sailing.domain.leaderboard.ScoringScheme;
import com.sap.sailing.domain.leaderboard.impl.FlexibleLeaderboardImpl;
import com.sap.sailing.domain.leaderboard.impl.LeaderboardTotalRankComparator;
import com.sap.sailing.domain.leaderboard.impl.RegattaLeaderboardImpl;
import com.sap.sailing.domain.leaderboard.impl.ThresholdBasedResultDiscardingRuleImpl;
import com.sap.sailing.domain.ranking.OneDesignRankingMetric;
import com.sap.sailing.domain.test.mock.MockedTrackedRaceWithStartTimeAndRanks;
import com.sap.sse.common.TimePoint;
import com.sap.sse.common.Util;
import com.sap.sse.common.impl.MillisecondsTimePoint;

/**
 * Executable, tests-first specification for the Formula Kite/iQFOiL format in issue #6218, using the Olympic-format
 * draft of 25 August 2026 and the clause ledger in {@code doc/scoring/6218/SPECIFICATION.md}. Qualification uses
 * Appendix A8.1 followed by A8.2; equal elimination-race results fall back to Qualification; equal Final wins use
 * Final race ranks from last to first and then Qualification. The first two qualifiers remain better than every
 * Semifinalist when the Final has not been sailed. Evolving Quarterfinal and Semifinal snapshots also protect
 * direct entrants when only some competitors have provisional scores, including loss and restoration of scores.
 * <p>
 * {@link #createCandidateScheme()} selects the new composed production preset. These tests are active: no disabled cases,
 * expected-failure assertions, or test-only implementation of the requested ranking algorithm hides a missing rule.
 * <p>
 * Fixtures use twenty competitors, six Qualification races with the usual configured discard after five races,
 * five Quarterfinalists (Qualification 6–10), five Semifinalists (3–5 plus two advancers), and four Finalists.
 * Qualification ranks identify competitors throughout; their names deliberately favor the opposite display order.
 * Manually entered numeric Qualification scores isolate series tie rules from tracking. Each fixture independently
 * verifies its Qualification on a real {@link FlexibleLeaderboardImpl}, including the discarded columns, before
 * testing the full {@link RegattaLeaderboard}. Earned Final wins are entered manually through score corrections.
 */
class FormulaKite2026TieSpecificationTest extends AbstractLeaderboardTest {
    private static final TimePoint AFTER = new MillisecondsTimePoint(/* millis */ 20000);
    private static final double TOLERANCE = 0.00000001;

    private enum QualificationDecision {
        POINTS, A8_1, A8_2
    }

    @BeforeAll
    static void requireEnabledJavaAssertions() {
        assertTrue(RaceColumnInSeriesImpl.class.desiredAssertionStatus(), "Run these specification tests with -ea");
    }

    /** S04: non-Medal participants retain full A8 even after the four Finalists have raced. */
    @TestFactory
    Stream<DynamicTest> openingSeriesNonFinalistsUseBothPartsOfA8() {
        return Stream.of(QualificationDecision.A8_1, QualificationDecision.A8_2).map((final QualificationDecision decision) ->
                DynamicTest.dynamicTest("opening-only q11/q12 / " + decision, () -> {
                    final Fixture fixture = new Fixture(decision, /* betterQualificationRank */ 11);
                    fixture.sailEliminations();
                    fixture.enterFinalCarryWins();
                    fixture.sail("F1", new int[] { 1, 2, 7, 6 });
                    fixture.assertOverallOrder(new int[] { 1, 2, 7, 6, 5, 4, 3, 10, 9, 8 });
                }));
    }

    /** S09: two DNF Quarterfinalists are ordered by Qualification, including ties decided there by either A8 part. */
    @TestFactory
    Stream<DynamicTest> quarterfinalDnfTieUsesIndependentQualificationRank() {
        return Arrays.stream(QualificationDecision.values()).map((final QualificationDecision decision) ->
                DynamicTest.dynamicTest("Quarterfinal q8/q9 both DNF / " + decision, () -> {
                    final Fixture fixture = new Fixture(decision, /* betterQualificationRank */ 8);
                    fixture.sailEliminations();
                    fixture.penalize("QF", MaxPointsReason.DNF, new int[] { 8, 9 });
                    fixture.assertEqualPenaltyScores("QF", /* firstQualificationRank */ 8, /* secondQualificationRank */ 9);
                    fixture.enterFinalCarryWins();
                    fixture.sail("F1", new int[] { 1, 2, 7, 6 });
                    fixture.assertOverallOrder(new int[] { 1, 2, 7, 6, 5, 4, 3, 10, 8, 9 });
                }));
    }

    /**
     * S11–S14: after C then D win, B/C/D each have one win; A's win ends the Final with two. The deciding race
     * is respectively F3, F2 or F1. Qualification favors B,C,D, so neither Qualification nor display order may
     * replace reverse Final race order. Equal DNF scores force traversal past one or two later races.
     */
    @TestFactory
    Stream<DynamicTest> equalFinalWinsUseLastThenEarlierFinalRaceRanks() {
        return IntStream.rangeClosed(/* startInclusive */ 1, /* endInclusive */ 3).mapToObj((final int decidingRace) ->
                DynamicTest.dynamicTest("equal Final wins / deciding race F" + decidingRace, () -> {
                    final Fixture fixture = new Fixture(QualificationDecision.POINTS, /* betterQualificationRank */ 6);
                    fixture.sailEliminations();
                    fixture.enterFinalCarryWins();
                    fixture.sail("F1", new int[] { 6, 1, 2, 7 });
                    fixture.sail("F2", new int[] { 7, 6, 2, 1 });
                    fixture.sail("F3", new int[] { 1, 7, 2, 6 });
                    if (decidingRace == 2) {
                        fixture.penalize("F3", MaxPointsReason.DNF, new int[] { 2, 6, 7 });
                        fixture.assertEqualPenaltyScores("F3", /* firstQualificationRank */ 2, /* secondQualificationRank */ 6);
                    } else if (decidingRace == 1) {
                        fixture.penalize("F2", MaxPointsReason.DNF, new int[] { 2, 6 });
                        fixture.penalize("F3", MaxPointsReason.DNF, new int[] { 2, 6 });
                        fixture.assertEqualPenaltyScores("F2", /* firstQualificationRank */ 2, /* secondQualificationRank */ 6);
                        fixture.assertEqualPenaltyScores("F3", /* firstQualificationRank */ 2, /* secondQualificationRank */ 6);
                    }
                    fixture.assertFinalWinTotals(new double[] { 2, 1, 1, 1 });
                    fixture.assertOverallOrder(decidingRace == 3
                            ? new int[] { 1, 7, 2, 6, 5, 4, 3, 10, 9, 8 }
                            : new int[] { 1, 7, 6, 2, 5, 4, 3, 10, 9, 8 });
                }));
    }

    /**
     * S11–S14: A carries one win and wins the only sailed Final race; B carries one and takes silver. C/D have
     * zero wins and equal penalty scores. Their Semifinal and raw tracked Final order favors D, whereas Qualification
     * favors C. The fallback must use Qualification directly, including its A8 result, rather than Semifinal order.
     * Did not finish (DNF) and disqualified (DSQ) are exercised separately and together through real penalty scoring.
     */
    @TestFactory
    Stream<DynamicTest> oneRaceFinalPenaltyTieUsesQualificationIncludingA8() {
        final MaxPointsReason[][] penalties = {
                { MaxPointsReason.DNF, MaxPointsReason.DNF },
                { MaxPointsReason.DSQ, MaxPointsReason.DSQ },
                { MaxPointsReason.DNF, MaxPointsReason.DSQ }
        };
        return Arrays.stream(QualificationDecision.values()).flatMap((final QualificationDecision decision) ->
                Arrays.stream(penalties).map((final MaxPointsReason[] reasons) ->
                        DynamicTest.dynamicTest("one-race Final C=" + reasons[0] + ", D=" + reasons[1] + " / " + decision, () -> {
                            final Fixture fixture = new Fixture(decision, /* betterQualificationRank */ 6);
                            fixture.sailEliminations();
                            fixture.enterFinalCarryWins();
                            fixture.sail("F1", new int[] { 1, 2, 7, 6 });
                            fixture.penalize("F1", reasons[0], new int[] { 6 });
                            fixture.penalize("F1", reasons[1], new int[] { 7 });
                            fixture.assertEqualPenaltyScores("F1", /* firstQualificationRank */ 6, /* secondQualificationRank */ 7);
                            fixture.assertFinalWinTotals(new double[] { 2, 1, 0, 0 });
                            fixture.assertOverallOrder(new int[] { 1, 2, 6, 7, 5, 4, 3, 10, 9, 8 });
                        })));
    }

    /**
     * S18: without a sailed Final, Qualification 1/2 are better than all five Semifinalists, whose Semifinal order
     * remains 7,6,5,4,3. Assignment and carry cells must not turn the zero-win advancers into an active Final result
     * that reorders 7/6 by Qualification. The three states isolate empty columns, registration, and entered carries.
     */
    @TestFactory
    Stream<DynamicTest> unsailedFinalProtectsTopTwoAndPreservesSemifinalOrder() {
        return Stream.of("empty", "assigned", "manual carry").map((final String state) ->
                DynamicTest.dynamicTest("unsailed Final / " + state, () -> {
                    final Fixture fixture = new Fixture(QualificationDecision.POINTS, /* betterQualificationRank */ 6);
                    fixture.sailEliminations();
                    if (!state.equals("empty")) {
                        fixture.registerFinalists();
                    }
                    if (state.equals("manual carry")) {
                        fixture.enterFinalCarryWins();
                    }
                    for (final String race : Arrays.asList("F1", "F2", "F3")) {
                        for (final int rank : new int[] { 1, 2, 6, 7 }) {
                            assertNull(fixture.leaderboard.getTotalPoints(fixture.competitor(rank), fixture.column(race), AFTER));
                        }
                    }
                    fixture.assertOverallOrder(new int[] { 1, 2, 7, 6, 5, 4, 3, 10, 9, 8 });
                }));
    }

    /** The production endpoint; the original tests-first checkpoint used the closest historical Kite preset. */
    private static ScoringScheme createCandidateScheme() {
        return DomainFactory.INSTANCE.createScoringScheme(ScoringSchemeType.LOW_POINT_2026_OLYMPIC_KITE_AND_IQFOIL);
    }

    @Test
    void liveFinalUsesAvailableWinsBeforeAnyoneReachesTarget() throws Exception {
        final Fixture fixture = new Fixture(QualificationDecision.POINTS, /* betterQualificationRank */ 6);
        fixture.sailEliminations();
        fixture.enterFinalCarryWins();
        fixture.sail("F1", new int[] { 6, 7, 1, 2 });
        fixture.assertFinalWinTotals(new double[] { 1, 1, 1, 0 });
        fixture.assertOverallOrder(new int[] { 6, 1, 2, 7, 5, 4, 3, 10, 9, 8 });
        fixture.sail("F2", new int[] { 7, 1, 2, 6 });
        fixture.assertFinalWinTotals(new double[] { 1, 1, 1, 1 });
        fixture.assertOverallOrder(new int[] { 7, 1, 2, 6, 5, 4, 3, 10, 9, 8 });
    }

    /** S12: later entered results cannot replace the first two-win outcome or its silver/bronze tie evidence. */
    @Test
    void postCompletionResultsAreExcludedAndCorrectionsReopenTheValidPrefix() throws Exception {
        final Fixture fixture = new Fixture(QualificationDecision.POINTS, /* betterQualificationRank */ 6);
        fixture.sailEliminations();
        fixture.enterFinalCarryWins();
        fixture.sail("F1", new int[] { 1, 2, 7, 6 });
        fixture.sail("F2", new int[] { 6, 7, 2, 1 });
        fixture.sail("F3", new int[] { 6, 7, 2, 1 });
        fixture.assertOverallOrder(new int[] { 1, 2, 7, 6, 5, 4, 3, 10, 9, 8 });
        fixture.assertFinalWinTotals(new double[] { 2, 1, 0, 0 });
        fixture.penalize("F1", MaxPointsReason.DSQ, new int[] { 1, 2 });
        fixture.assertOverallOrder(new int[] { 6, 7, 2, 1, 5, 4, 3, 10, 9, 8 });
        fixture.assertFinalWinTotals(new double[] { 1, 1, 2, 1 });
    }

    /**
     * Like historical Kite, actual viewer race cells retain effective race scores while the overall
     * Final total counts wins. In particular, a fourth-place cell still shows four even though that
     * race contributes no win; the competitor's manually entered carry remains one in the total.
     */
    @Test
    void manualResultsExposeRaceScoresAndEarnedCarriesWithWinTotalsInTheViewerDto() throws Exception {
        final Fixture fixture = new Fixture(QualificationDecision.POINTS, /* betterQualificationRank */ 6);
        fixture.enterFinalCarryWins();
        final String[] eliminationColumns = { "QF", "SF" };
        final int[][] eliminationOrders = { { 6, 7, 10, 9, 8 }, { 7, 6, 5, 4, 3 } };
        for (int stage = 0; stage < eliminationColumns.length; stage++) {
            final RaceColumn column = fixture.column(eliminationColumns[stage]);
            fixture.register(column, fixture.competitors(eliminationOrders[stage]));
            for (int place = 0; place < eliminationOrders[stage].length; place++) {
                fixture.leaderboard.getScoreCorrection().correctScore(fixture.competitor(eliminationOrders[stage][place]),
                        column, place + 1);
            }
        }
        final int[] ranks = { 1, 7, 6, 2 };
        for (int index = 0; index < ranks.length; index++) {
            fixture.leaderboard.getScoreCorrection().correctScore(fixture.competitor(ranks[index]), fixture.column("F1"), index + 1);
        }
        final LeaderboardDTO dto = fixture.leaderboard.getLeaderboardDTO(AFTER, Collections.emptySet(),
                /* addOverallDetails */ false, /* trackedRegattaRegistry */ null, DomainFactory.INSTANCE,
                /* fillTotalPointsUncorrected */ false);
        int finalCells = 0;
        int eliminationCells = 0;
        for (final LeaderboardRowDTO row : dto.rows.values()) {
            final LeaderboardEntryDTO entry = row.fieldsByRaceColumnName.get("F1");
            if (entry != null && entry.totalPoints != null) {
                finalCells++;
                assertEquals(entry.totalPoints, entry.netPoints);
                assertNull(entry.totalPointsUncorrected);
                assertEquals(entry.totalPoints == 1.0 || entry.totalPoints == 4.0 ? 1.0 : 0.0,
                        row.fieldsByRaceColumnName.get("Carry").netPoints);
                assertEquals(entry.totalPoints == 1.0 ? 2.0 : entry.totalPoints == 4.0 ? 1.0 : 0.0, row.netPoints);
            }
            for (final String column : eliminationColumns) {
                final LeaderboardEntryDTO elimination = row.fieldsByRaceColumnName.get(column);
                if (elimination != null && elimination.totalPoints != null) {
                    eliminationCells++;
                    assertEquals(elimination.totalPoints, elimination.netPoints);
                    assertNull(elimination.totalPointsUncorrected);
                }
            }
        }
        assertEquals(/* expected */ 4, finalCells);
        assertEquals(/* expected */ 10, eliminationCells);
        assertEquals(/* expected */ 4.0, fixture.leaderboard.getTotalPoints(fixture.competitor(/* qualificationRank */ 2),
                fixture.column("F1"), AFTER), TOLERANCE);
    }

    /** S03: independent Qualification retains separate pools, even when pooling would reverse the decision. */
    @Test
    void preliminaryAndEliminationQualificationPoolsRemainIndependent() throws Exception {
        final Fixture fixture = new Fixture(QualificationDecision.POINTS, /* betterQualificationRank */ 6,
                /* splitQualificationPools */ true);
        final int[][] scores = { { 20, 19, 1, 1, 1, 1 }, { 4, 4, 4, 4, 4, 4 } };
        for (int sailor = 0; sailor < scores.length; sailor++) {
            for (int race = 0; race < scores[sailor].length; race++) {
                fixture.leaderboard.getScoreCorrection().correctScore(fixture.competitor(sailor + 1),
                        fixture.column("Q" + (race + 1)), scores[sailor][race]);
                fixture.qualification.getScoreCorrection().correctScore(fixture.competitor(sailor + 1),
                        fixture.qualification.getRaceColumnByName("Q" + (race + 1)), scores[sailor][race]);
            }
        }
        assertEquals(/* expected */ 22.0, fixture.leaderboard.getNetPoints(fixture.competitor(/* qualificationRank */ 1), AFTER), TOLERANCE);
        assertEquals(/* expected */ 16.0, fixture.leaderboard.getNetPoints(fixture.competitor(/* qualificationRank */ 2), AFTER), TOLERANCE);
        final Set<RaceColumn> discards = fixture.leaderboard.getResultDiscardingRule().getDiscardedRaceColumns(
                fixture.competitor(/* qualificationRank */ 1), fixture.leaderboard, fixture.leaderboard.getRaceColumns(),
                AFTER, fixture.leaderboard.getScoringScheme());
        assertEquals(/* expected */ 2, discards.size());
        assertTrue(discards.contains(fixture.column("Q1")));
        assertTrue(discards.stream().anyMatch(column -> column.getName().matches("Q[456]")));
        final LeaderboardTotalRankComparator comparator = new LeaderboardTotalRankComparator(fixture.leaderboard, AFTER,
                fixture.leaderboard.getScoringScheme(), /* nullScoresAreBetter */ false,
                fixture.leaderboard.getRaceColumns(), /* cache */ null);
        assertTrue(comparator.compare(fixture.competitor(/* qualificationRank */ 2), fixture.competitor(/* qualificationRank */ 1)) < 0);
        fixture.qualification.setCrossLeaderboardResultDiscardingRule(new ThresholdBasedResultDiscardingRuleImpl(new int[] { 3, 6 }));
        assertEquals(/* expected */ 4.0, fixture.qualification.getNetPoints(fixture.competitor(/* qualificationRank */ 1), AFTER), TOLERANCE);
        assertTrue(new LeaderboardTotalRankComparator(fixture.qualification, AFTER, fixture.qualification.getScoringScheme(),
                /* nullScoresAreBetter */ false, fixture.qualification.getRaceColumns(), /* cache */ null)
                .compare(fixture.competitor(/* qualificationRank */ 1), fixture.competitor(/* qualificationRank */ 2)) < 0);
    }

    @Test
    void incompatibleEliminationDiscardsAreReportedInsteadOfIgnored() throws Exception {
        final Fixture fixture = new Fixture(QualificationDecision.POINTS, /* betterQualificationRank */ 6);
        ((RaceColumnInSeries) fixture.column("F1")).getSeries().setResultDiscardingRule(
                new ThresholdBasedResultDiscardingRuleImpl(new int[] { 2 }));
        assertThrows(IllegalArgumentException.class, () -> fixture.leaderboard.getCompetitorsFromBestToWorst(AFTER));
    }

    /** S03: configured allowances are selected from the requested prefix, not the later completed event. */
    @Test
    void qualificationDiscardBoundariesAndNondefaultSettingsUseAuthoritativeConfiguration() throws Exception {
        final Fixture fixture = new Fixture(QualificationDecision.POINTS, /* betterQualificationRank */ 6);
        final Series opening = ((RaceColumnInSeries) fixture.column("Q1")).getSeries();
        for (int race = 7; race <= 12; race++) {
            final RaceColumn column = opening.addRaceColumn("Q" + race, /* trackedRegattaRegistry */ null);
            fixture.register(column, fixture.qualificationOrder);
            for (int rank = 1; rank <= 20; rank++) {
                fixture.leaderboard.getScoreCorrection().correctScore(fixture.competitor(rank), column, rank);
            }
        }
        final List<RaceColumn> openingColumns = new ArrayList<>(Util.asList(opening.getRaceColumns()));
        for (final int races : new int[] { 0, 1, 4, 5, 6, 9, 10, 11, 12 }) {
            final List<RaceColumn> prefix = openingColumns.subList(/* fromIndex */ 0, races);
            final int expectedDiscards = races < 5 ? 0 : races < 10 ? 1 : 2;
            final Set<RaceColumn> discards = fixture.leaderboard.getResultDiscardingRule().getDiscardedRaceColumns(
                    fixture.competitor(/* qualificationRank */ 1), fixture.leaderboard, prefix, AFTER,
                    fixture.leaderboard.getScoringScheme());
            assertEquals(expectedDiscards, discards.size());
            assertEquals((double) (races - expectedDiscards), fixture.leaderboard.getScoringScheme().getNetPoints(
                    (RegattaLeaderboardImpl) fixture.leaderboard, fixture.competitor(/* qualificationRank */ 1), prefix, AFTER), TOLERANCE);
        }
        opening.setResultDiscardingRule(new ThresholdBasedResultDiscardingRuleImpl(new int[] { 4 }));
        assertEquals(/* expected */ 11.0, fixture.leaderboard.getNetPoints(fixture.competitor(/* qualificationRank */ 1), AFTER), TOLERANCE);
    }

    /** Preset persistence/replication retains a recipe, never a calculation-local result or domain callback closure. */
    @Test
    void serializedPresetRecreatesItsIndependentLeaderboardRankingPolicy() throws Exception {
        final Fixture fixture = new Fixture(QualificationDecision.POINTS, /* betterQualificationRank */ 6);
        fixture.sailEliminations();
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (final ObjectOutputStream output = new ObjectOutputStream(bytes)) {
            output.writeObject(createCandidateScheme());
        }
        final ScoringScheme restored;
        try (final ObjectInputStream input = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            restored = (ScoringScheme) input.readObject();
        }
        assertEquals(ScoringSchemeType.LOW_POINT_2026_OLYMPIC_KITE_AND_IQFOIL, restored.getType());
        final List<Competitor> result = new ArrayList<>(fixture.qualificationOrder);
        result.sort(new LeaderboardTotalRankComparator(fixture.leaderboard, AFTER, restored,
                /* nullScoresAreBetter */ false, fixture.leaderboard.getRaceColumns(), /* cache */ null));
        final List<Competitor> expected = fixture.competitors(new int[] { 1, 2, 7, 6, 5, 4, 3, 10, 9, 8 });
        expected.addAll(fixture.qualificationOrder.subList(/* fromIndex */ 10, fixture.qualificationOrder.size()));
        assertEquals(expected, result);
    }

    @Test
    void removingAllFinalSourcesRestoresSemifinalOrderDespiteRemainingCarriesAndAssignments() throws Exception {
        final Fixture fixture = new Fixture(QualificationDecision.POINTS, /* betterQualificationRank */ 6);
        fixture.sailEliminations();
        fixture.enterFinalCarryWins();
        fixture.sail("F1", new int[] { 1, 2, 7, 6 });
        fixture.penalize("F1", MaxPointsReason.DNF, new int[] { 6, 7 });
        fixture.assertOverallOrder(new int[] { 1, 2, 6, 7, 5, 4, 3, 10, 9, 8 });
        fixture.clearFinalRaces();
        fixture.assertOverallOrder(new int[] { 1, 2, 7, 6, 5, 4, 3, 10, 9, 8 });
        fixture.sail("F1", new int[] { 2, 1, 6, 7 });
        fixture.assertOverallOrder(new int[] { 2, 1, 6, 7, 5, 4, 3, 10, 9, 8 });
    }

    @Test
    void prefixCalculationDoesNotSeeLaterFinalResultsOrAssignments() throws Exception {
        final Fixture fixture = new Fixture(QualificationDecision.POINTS, /* betterQualificationRank */ 6);
        fixture.sailEliminations();
        fixture.enterFinalCarryWins();
        fixture.sail("F1", new int[] { 2, 1, 6, 7 });
        final List<RaceColumn> columns = Util.asList(fixture.leaderboard.getRaceColumns());
        final List<Competitor> expected = fixture.competitors(new int[] { 1, 2, 3, 4, 5, 6, 7, 10, 9, 8 });
        expected.addAll(fixture.qualificationOrder.subList(/* fromIndex */ 10, fixture.qualificationOrder.size()));
        final List<Competitor> actual = new ArrayList<>(fixture.qualificationOrder);
        actual.sort(new LeaderboardTotalRankComparator(fixture.leaderboard, AFTER, fixture.leaderboard.getScoringScheme(),
                /* nullScoresAreBetter */ false, columns.subList(/* fromIndex */ 0, /* toIndex */ 7), /* cache */ null));
        assertEquals(expected, actual);
    }

    /**
     * S04/S08 and the agreed live-standings policy: Qualification 1–5 bypass the Quarterfinal and remain better
     * than all five participants as provisional leaders change. Missing individual scores are neither finishes
     * nor penalties; a one-score live snapshot does not assert that an insufficient-finisher race may complete.
     * Each source variant checks registration alone, partial and complete provisional orders, loss of all scores,
     * and re-entry. Literal expectations include all twenty competitors and every ordered comparator pair.
     */
    @TestFactory
    Stream<DynamicTest> liveQuarterfinalProtectsDirectEntrantsAsProvisionalScoresChange() {
        return Stream.of(/* tracked */ false, /* tracked */ true).map((final Boolean tracked) ->
                DynamicTest.dynamicTest("live Quarterfinal / " + (tracked ? "tracked ranks" : "manual scores"), () -> {
                    final Fixture fixture = new Fixture(QualificationDecision.POINTS, /* betterQualificationRank */ 6);
                    final int[] participants = { 6, 7, 8, 9, 10 };
                    fixture.register(fixture.column("QF"), fixture.competitors(participants));
                    fixture.assertOverallOrder(new int[] { 1, 2, 3, 4, 5, 6, 7, 8, 9, 10 });
                    final int[][] snapshots = { { 8 }, { 10, 8 }, { 7, 6, 10 }, { 9, 8, 7, 10, 6 }, {}, { 10, 6 } };
                    final int[][] expected = {
                            { 1, 2, 3, 4, 5, 8, 6, 7, 9, 10 },
                            { 1, 2, 3, 4, 5, 10, 8, 6, 7, 9 },
                            { 1, 2, 3, 4, 5, 7, 6, 10, 8, 9 },
                            { 1, 2, 3, 4, 5, 9, 8, 7, 10, 6 },
                            { 1, 2, 3, 4, 5, 6, 7, 8, 9, 10 },
                            { 1, 2, 3, 4, 5, 10, 6, 7, 8, 9 }
                    };
                    for (int snapshot = 0; snapshot < snapshots.length; snapshot++) {
                        fixture.setLiveStageSnapshot("QF", tracked, participants, snapshots[snapshot]);
                        fixture.assertOverallOrder(expected[snapshot]);
                    }
                }));
    }

    /**
     * S04/S08 and the agreed live-standings policy: Qualification 1/2 bypass the Semifinal, even when its live
     * leader changes between a direct Semifinal entrant and a Quarterfinal advancer. Both Quarterfinal advancers
     * remain above its eliminated competitors while their own Semifinal scores are missing. Removing every
     * Semifinal score restores the Quarterfinal order despite retained assignments; re-entry activates the
     * Semifinal again. Manual and tracked inputs use the same literal full-field and pairwise expectations.
     */
    @TestFactory
    Stream<DynamicTest> liveSemifinalProtectsDirectFinalistsAsProvisionalScoresChange() {
        return Stream.of(/* tracked */ false, /* tracked */ true).map((final Boolean tracked) ->
                DynamicTest.dynamicTest("live Semifinal / " + (tracked ? "tracked ranks" : "manual scores"), () -> {
                    final Fixture fixture = new Fixture(QualificationDecision.POINTS, /* betterQualificationRank */ 6);
                    fixture.sail("QF", new int[] { 8, 10, 6, 9, 7 });
                    final int[] participants = { 3, 4, 5, 8, 10 };
                    fixture.register(fixture.column("SF"), fixture.competitors(participants));
                    fixture.assertOverallOrder(new int[] { 1, 2, 3, 4, 5, 8, 10, 6, 9, 7 });
                    final int[][] snapshots = { { 10 }, { 4, 10 }, { 8, 3, 5 }, { 5, 10, 4, 8, 3 }, {}, { 10, 8 } };
                    final int[][] expected = {
                            { 1, 2, 10, 3, 4, 5, 8, 6, 9, 7 },
                            { 1, 2, 4, 10, 3, 5, 8, 6, 9, 7 },
                            { 1, 2, 8, 3, 5, 4, 10, 6, 9, 7 },
                            { 1, 2, 5, 10, 4, 8, 3, 6, 9, 7 },
                            { 1, 2, 3, 4, 5, 8, 10, 6, 9, 7 },
                            { 1, 2, 10, 8, 3, 4, 5, 6, 9, 7 }
                    };
                    for (int snapshot = 0; snapshot < snapshots.length; snapshot++) {
                        fixture.setLiveStageSnapshot("SF", tracked, participants, snapshots[snapshot]);
                        fixture.assertOverallOrder(expected[snapshot]);
                    }
                }));
    }

    @Test
    void activeFinalKeepsBothSemifinalAdvancersAheadOfEliminatedSailorsDespiteMissingIndividualScores() throws Exception {
        final Fixture fixture = new Fixture(QualificationDecision.POINTS, /* betterQualificationRank */ 6);
        fixture.sailEliminations();
        fixture.enterFinalCarryWins();
        fixture.leaderboard.getScoreCorrection().correctScore(fixture.competitor(/* qualificationRank */ 1),
                fixture.column("F1"), /* points */ 1.0);
        fixture.leaderboard.getScoreCorrection().correctScore(fixture.competitor(/* qualificationRank */ 2),
                fixture.column("F1"), /* points */ 2.0);
        fixture.assertOverallOrder(new int[] { 1, 2, 6, 7, 5, 4, 3, 10, 9, 8 });
    }

    @TestFactory
    Stream<DynamicTest> realFlexibleLeaderboardUsesTheSameBoundStageResultsAndManualCarries() {
        return Stream.of(/* sailedFinal */ false, /* sailedFinal */ true).map((final Boolean sailedFinal) ->
                DynamicTest.dynamicTest("actual flexible #6218 / sailed Final=" + sailedFinal, () -> {
                    final Fixture source = new Fixture(QualificationDecision.A8_2, /* betterQualificationRank */ 6);
                    source.sailEliminations();
                    source.enterFinalCarryWins();
                    if (sailedFinal) {
                        source.sail("F1", new int[] { 6, 1, 7, 2 });
                        source.sail("F2", new int[] { 2, 7, 1, 6 });
                    }
                    final FlexibleLeaderboard flexible = new FlexibleLeaderboardImpl("Real flexible #6218 replay",
                            new ThresholdBasedResultDiscardingRuleImpl(new int[] { 5, 10 }), createCandidateScheme(),
                            /* courseArea */ null);
                    for (final RaceColumn original : source.leaderboard.getRaceColumns()) {
                        final RaceColumn copied = flexible.addRaceColumn(original.getName(), original.isMedalRace());
                        copied.setFactor(original.getExplicitFactor());
                        for (final Competitor competitor : source.qualificationOrder) {
                            final Double score = source.leaderboard.getTotalPoints(competitor, original, AFTER);
                            if (score != null) {
                                source.register(copied, Collections.singletonList(competitor));
                                flexible.getScoreCorrection().correctScore(competitor, copied, score);
                            }
                        }
                    }
                    final List<Competitor> expected = source.competitors(sailedFinal
                            ? new int[] { 2, 1, 6, 7, 5, 4, 3, 10, 9, 8 }
                            : new int[] { 1, 2, 7, 6, 5, 4, 3, 10, 9, 8 });
                    expected.addAll(source.qualificationOrder.subList(/* fromIndex */ 10, source.qualificationOrder.size()));
                    assertOrder(flexible, expected);
                    if (sailedFinal) {
                        final double[] wins = { 1, 2, 1, 0 };
                        final int[] ranks = { 1, 2, 6, 7 };
                        for (int index = 0; index < ranks.length; index++) {
                            assertEquals(wins[index], flexible.getNetPoints(source.competitor(ranks[index]), AFTER), TOLERANCE);
                        }
                    }
                }));
    }

    @Test
    void finalWinCellsAndLegRanksRetainDifferentMeanings() throws Exception {
        final Fixture fixture = new Fixture(QualificationDecision.POINTS, /* betterQualificationRank */ 6);
        fixture.sailEliminations();
        fixture.enterFinalCarryWins();
        fixture.sail("F1", new int[] { 1, 7, 6, 2 });
        final ScoringScheme scheme = fixture.leaderboard.getScoringScheme();
        for (final int qualifier : new int[] { 1, 2, 6, 7 }) {
            final Competitor competitor = fixture.competitor(qualifier);
            assertEquals(qualifier == 1 ? 1.0 : 0.0, scheme.getNetPointsForScoreSum(
                    (com.sap.sailing.domain.leaderboard.impl.AbstractSimpleLeaderboardImpl) fixture.leaderboard,
                    competitor, fixture.column("F1"), AFTER, Collections.emptySet()));
        }
        assertEquals(/* expected */ 4, fixture.leaderboard.getTrackedRank(fixture.competitor(/* qualificationRank */ 2),
                fixture.column("F1"), AFTER, /* cache */ null));
        assertEquals(/* expected */ 5.0, fixture.leaderboard.getNetPoints(fixture.competitor(/* qualificationRank */ 3), AFTER), TOLERANCE);
        fixture.assertFinalWinTotals(new double[] { 2, 1, 0, 0 });
    }

    /**
     * Independently enumerate all normal terminal finishing histories: 12 one-race, 216 two-race and
     * 1,728 three-race histories. The reference uses literal rank permutations and manual starting credits,
     * never a production comparator. Every history checks all twenty positions and all ordered pairs.
     */
    @Test
    void all1956OrdinaryTerminalFinalHistories() throws Exception {
        final Fixture fixture = new Fixture(QualificationDecision.POINTS, /* betterQualificationRank */ 6);
        fixture.sailEliminations();
        fixture.enterFinalCarryWins();
        final List<int[]> permutations = new ArrayList<>();
        for (final int a : new int[] { 1, 2, 6, 7 }) {
            for (final int b : new int[] { 1, 2, 6, 7 }) {
                for (final int c : new int[] { 1, 2, 6, 7 }) {
                    for (final int d : new int[] { 1, 2, 6, 7 }) {
                        if (a != b && a != c && a != d && b != c && b != d && c != d) {
                            permutations.add(new int[] { a, b, c, d });
                        }
                    }
                }
            }
        }
        final int[] totals = new int[3];
        verifyFinalHistories(fixture, permutations, new ArrayList<>(), new int[] { 1, 1, 0, 0 }, totals);
        assertEquals(Arrays.asList(/* oneRace */ 12, /* twoRaces */ 216, /* threeRaces */ 1728),
                Arrays.asList(totals[0], totals[1], totals[2]));
    }

    private static void verifyFinalHistories(final Fixture fixture, final List<int[]> permutations,
            final List<int[]> prefix, final int[] wins, final int[] totals) {
        final List<Integer> qualifiers = Arrays.asList(/* A */ 1, /* B */ 2, /* C */ 6, /* D */ 7);
        for (final int[] finish : permutations) {
            final int[] updatedWins = wins.clone();
            updatedWins[qualifiers.indexOf(finish[0])]++;
            final List<int[]> races = new ArrayList<>(prefix);
            races.add(finish);
            if (Arrays.stream(updatedWins).max().getAsInt() == 2) {
                totals[races.size() - 1]++;
                fixture.clearFinalRaces();
                for (int index = 0; index < races.size(); index++) {
                    fixture.sail("F" + (index + 1), races.get(index));
                }
                final List<Integer> expectedFinal = new ArrayList<>(qualifiers);
                expectedFinal.sort((first, second) -> {
                    int result = Integer.compare(updatedWins[qualifiers.indexOf(second)], updatedWins[qualifiers.indexOf(first)]);
                    for (int race = races.size() - 1; race >= 0 && result == 0; race--) {
                        final List<Integer> order = Arrays.stream(races.get(race)).boxed().collect(java.util.stream.Collectors.toList());
                        result = Integer.compare(order.indexOf(first), order.indexOf(second));
                    }
                    if (result == 0) {
                        result = Integer.compare(first, second);
                    }
                    return result;
                });
                final int[] expected = { expectedFinal.get(/* index */ 0), expectedFinal.get(/* index */ 1),
                        expectedFinal.get(/* index */ 2), expectedFinal.get(/* index */ 3), 5, 4, 3, 10, 9, 8 };
                fixture.assertOverallOrder(expected);
                fixture.assertFinalWinTotals(Arrays.stream(updatedWins).asDoubleStream().toArray());
            } else {
                assertTrue(races.size() < 3);
                verifyFinalHistories(fixture, permutations, races, updatedWins, totals);
            }
        }
    }

    private static Series createSeries(final String name, final boolean medal, final String... columnNames) {
        final Series result = new SeriesImpl(name, medal, /* isFleetsCanRunInParallel */ false,
                Collections.singletonList(new FleetImpl("Default")), Arrays.asList(columnNames), /* trackedRegattaRegistry */ null);
        result.setStartsWithZeroScore(medal);
        result.setResultDiscardingRule(new ThresholdBasedResultDiscardingRuleImpl(medal ? new int[0] : new int[] { 5, 10 }));
        return result;
    }

    /** Mutable race inputs around real leaderboards; expected orders are always literal sporting expectations. */
    private static class Fixture {
        private final List<Competitor> qualificationOrder = new ArrayList<>();
        private final RegattaLeaderboard leaderboard;
        private final FlexibleLeaderboard qualification;

        private Fixture(final QualificationDecision decision, final int betterQualificationRank)
                throws CompetitorRegistrationOnRaceLogDisabledException {
            this(decision, betterQualificationRank, /* splitQualificationPools */ false);
        }

        private Fixture(final QualificationDecision decision, final int betterQualificationRank, final boolean splitQualificationPools)
                throws CompetitorRegistrationOnRaceLogDisabledException {
            for (int rank = 1; rank <= 20; rank++) {
                qualificationOrder.add(createCompetitorWithBoat(String.format("Name-%02d (q%02d)", 21 - rank, rank)));
            }
            final Series opening = createSeries("Qualification", /* medal */ false, "Q1", "Q2", "Q3", "Q4", "Q5", "Q6");
            final Series quarterfinal = createSeries("Quarterfinal", /* medal */ true, "QF");
            final Series semifinal = createSeries("Semifinal", /* medal */ true, "SF");
            final Series finalSeries = createSeries("Final", /* medal */ true, "Carry", "F1", "F2", "F3");
            finalSeries.setFirstColumnIsNonDiscardableCarryForward(true);
            final List<Series> series = new ArrayList<>();
            if (splitQualificationPools) {
                final Series preliminary = createSeries("Preliminary", /* medal */ false, "Q1", "Q2", "Q3");
                final Series elimination = createSeries("Elimination", /* medal */ false, "Q4", "Q5", "Q6");
                preliminary.setResultDiscardingRule(new ThresholdBasedResultDiscardingRuleImpl(new int[] { 3 }));
                elimination.setResultDiscardingRule(new ThresholdBasedResultDiscardingRuleImpl(new int[] { 3 }));
                series.addAll(Arrays.asList(preliminary, elimination));
            } else {
                series.add(opening);
            }
            series.addAll(Arrays.asList(quarterfinal, semifinal, finalSeries));
            final Regatta regatta = new RegattaImpl("#6218 tie specification",
                    DomainFactory.INSTANCE.getOrCreateBoatClass("Formula Kite", /* typicallyStartsUpwind */ true),
                    /* canBoatsOfCompetitorsChangePerRace */ false, CompetitorRegistrationType.CLOSED,
                    /* startDate */ null, /* endDate */ null, series,
                    /* persistent */ false, createCandidateScheme(), "6218-ties", /* courseArea */ null,
                    OneDesignRankingMetric::new, /* registrationLinkSecret */ null);
            leaderboard = new RegattaLeaderboardImpl(regatta, new ThresholdBasedResultDiscardingRuleImpl(new int[0]));
            qualification = new FlexibleLeaderboardImpl("Independent Qualification",
                    new ThresholdBasedResultDiscardingRuleImpl(new int[] { 5, 10 }),
                    DomainFactory.INSTANCE.createScoringScheme(ScoringSchemeType.LOW_POINT), /* courseArea */ null);
            for (int race = 1; race <= 6; race++) {
                final RaceColumn source = column("Q" + race);
                final RaceColumn independent = qualification.addRaceColumn("Q" + race, /* medalRace */ false);
                register(source, qualificationOrder);
                register(independent, qualificationOrder);
                for (int rank = 1; rank <= 20; rank++) {
                    final double points = qualificationScore(decision, betterQualificationRank, rank, race);
                    leaderboard.getScoreCorrection().correctScore(competitor(rank), source, points);
                    qualification.getScoreCorrection().correctScore(competitor(rank), independent, points);
                }
            }
            assertOrder(qualification, qualificationOrder);
            assertOrder(leaderboard, qualificationOrder);
            if (decision != QualificationDecision.POINTS) {
                final Competitor better = competitor(betterQualificationRank);
                final Competitor worse = competitor(betterQualificationRank + 1);
                assertEquals(5.0 * betterQualificationRank + 4, qualification.getNetPoints(better, AFTER), TOLERANCE);
                assertEquals(qualification.getNetPoints(better, AFTER), qualification.getNetPoints(worse, AFTER), TOLERANCE);
                for (final Competitor tied : Arrays.asList(better, worse)) {
                    final Set<RaceColumn> discarded = qualification.getResultDiscardingRule().getDiscardedRaceColumns(tied,
                            qualification, qualification.getRaceColumns(), AFTER, qualification.getScoringScheme());
                    assertEquals(Collections.singleton(qualification.getRaceColumnByName("Q6")), discarded);
                }
            }
        }

        /**
         * At k/k+1, the two A8.1 vectors have equal net totals but different best scores; A8.2 alone favors the worse
         * qualifier. The A8.2 vectors have identical multisets and differ last in Q2. Both discard the common Q6=20.
         * Other competitors score their rank in each race, keeping the tied pair between their original neighbors.
         */
        private double qualificationScore(final QualificationDecision decision, final int k, final int rank, final int race) {
            final double result;
            if (decision != QualificationDecision.POINTS && (rank == k || rank == k + 1)) {
                final int[] better = decision == QualificationDecision.A8_1
                        ? new int[] { k - 2, k, k + 1, k + 2, k + 3, 20 }
                        : new int[] { k, k - 1, k + 1, k + 2, k + 2, 20 };
                final int[] worse = decision == QualificationDecision.A8_1
                        ? new int[] { k - 1, k, k + 1, k + 1, k + 3, 20 }
                        : new int[] { k - 1, k, k + 1, k + 2, k + 2, 20 };
                result = (rank == k ? better : worse)[race - 1];
            } else {
                result = rank;
            }
            return result;
        }

        private Competitor competitor(final int qualificationRank) {
            return qualificationOrder.get(qualificationRank - 1);
        }

        private RaceColumn column(final String name) {
            return leaderboard.getRaceColumnByName(name);
        }

        private List<Competitor> competitors(final int[] qualificationRanks) {
            final List<Competitor> result = new ArrayList<>();
            for (final int rank : qualificationRanks) {
                result.add(competitor(rank));
            }
            return result;
        }

        private void register(final RaceColumn column, final List<Competitor> entries)
                throws CompetitorRegistrationOnRaceLogDisabledException {
            final Fleet fleet = Util.first(column.getFleets());
            column.enableCompetitorRegistrationOnRaceLog(fleet);
            for (final Competitor competitor : entries) {
                column.registerCompetitor((CompetitorWithBoat) competitor, fleet);
            }
        }

        private void sail(final String name, final int[] finishingOrder) {
            final RaceColumn race = column(name);
            race.setFactor(/* factor */ 1.0);
            final TimePoint start = new MillisecondsTimePoint(1000L * (1 + Util.indexOf(leaderboard.getRaceColumns(), race)));
            race.setTrackedRace(Util.first(race.getFleets()), new MockedTrackedRaceWithStartTimeAndRanks(start, competitors(finishingOrder)));
        }

        private void sailEliminations() {
            sail("QF", new int[] { 6, 7, 10, 9, 8 });
            sail("SF", new int[] { 7, 6, 5, 4, 3 });
        }

        /**
         * Supplies provisional scores without declaring the stage completed. Tracking keeps the full registered
         * population, reports missing ranks as zero, and explicitly remains live with no finishing/finished time.
         * Manual snapshots replace absolute corrections instead. Checking every score, including direct entrants'
         * absent cells, prevents the fixture from silently turning missing evidence into a numeric score or penalty.
         */
        private void setLiveStageSnapshot(final String name, final boolean tracked, final int[] participants,
                final int[] provisionalOrder) {
            final RaceColumn column = column(name);
            final List<Competitor> scored = competitors(provisionalOrder);
            if (tracked) {
                final List<Competitor> raceOrder = new ArrayList<>(scored);
                for (final Competitor participant : competitors(participants)) {
                    if (!raceOrder.contains(participant)) {
                        raceOrder.add(participant);
                    }
                }
                final MockedTrackedRaceWithStartTimeAndRanks race = spy(new MockedTrackedRaceWithStartTimeAndRanks(
                        new MillisecondsTimePoint(/* millis */ 7000), raceOrder));
                doReturn(/* toBeReturned */ true).when(race).isLive(AFTER);
                for (final Competitor participant : raceOrder) {
                    final int rank = scored.indexOf(participant) + 1;
                    doReturn(rank).when(race).getRank(participant);
                    doReturn(rank).when(race).getRank(eq(participant), eq(AFTER), any());
                }
                column.setTrackedRace(Util.first(column.getFleets()), race);
                assertTrue(race.hasStarted(AFTER));
                assertTrue(race.isLive(AFTER));
                assertNull(race.getFinishingTime());
                assertNull(race.getFinishedTime());
            } else {
                for (final Competitor participant : competitors(participants)) {
                    leaderboard.getScoreCorrection().uncorrectScore(participant, column);
                }
                for (int place = 0; place < scored.size(); place++) {
                    leaderboard.getScoreCorrection().correctScore(scored.get(place), column, place + 1);
                }
            }
            for (final Competitor competitor : qualificationOrder) {
                final int place = scored.indexOf(competitor);
                final Double expected = place < 0 ? null : (double) (place + 1);
                assertEquals(expected, leaderboard.getTotalPoints(competitor, column, AFTER), competitor.getName());
                assertEquals(MaxPointsReason.NONE, leaderboard.getMaxPointsReason(competitor, column, AFTER));
            }
        }

        private void clearFinalRaces() {
            for (final String name : Arrays.asList("F1", "F2", "F3")) {
                final RaceColumn race = column(name);
                race.setTrackedRace(Util.first(race.getFleets()), /* race */ null);
                for (final int qualifier : new int[] { 1, 2, 6, 7 }) {
                    leaderboard.getScoreCorrection().uncorrectScore(competitor(qualifier), race);
                    leaderboard.getScoreCorrection().uncorrectScoreIncrementally(competitor(qualifier), race);
                    leaderboard.getScoreCorrection().setMaxPointsReason(competitor(qualifier), race, MaxPointsReason.NONE);
                }
            }
        }

        private void registerFinalists() throws CompetitorRegistrationOnRaceLogDisabledException {
            for (final String name : Arrays.asList("Carry", "F1", "F2", "F3")) {
                register(column(name), competitors(new int[] { 1, 2, 6, 7 }));
            }
        }

        private void enterFinalCarryWins() throws CompetitorRegistrationOnRaceLogDisabledException {
            registerFinalists();
            final RaceColumn carry = column("Carry");
            carry.setFactor(/* factor */ 1.0);
            for (final int rank : new int[] { 1, 2, 6, 7 }) {
                assertNull(leaderboard.getTotalPoints(competitor(rank), carry, AFTER), "No automatically awarded carry wins");
                final double wins = rank <= 2 ? 1 : 0;
                leaderboard.getScoreCorrection().correctScore(competitor(rank), carry, wins);
                assertEquals(wins, leaderboard.getTotalPoints(competitor(rank), carry, AFTER), TOLERANCE);
            }
        }

        private void penalize(final String name, final MaxPointsReason reason, final int[] ranks) {
            for (final int rank : ranks) {
                leaderboard.getScoreCorrection().setMaxPointsReason(competitor(rank), column(name), reason);
                assertEquals(reason, leaderboard.getMaxPointsReason(competitor(rank), column(name), AFTER));
                assertFalse(leaderboard.isWin(competitor(rank), column(name), AFTER), "A penalty is not a race win");
            }
        }

        private void assertEqualPenaltyScores(final String name, final int firstQualificationRank, final int secondQualificationRank) {
            final Double first = leaderboard.getTotalPoints(competitor(firstQualificationRank), column(name), AFTER);
            final Double second = leaderboard.getTotalPoints(competitor(secondQualificationRank), column(name), AFTER);
            assertTrue(first != null && first > 1, "Penalties must produce actual equal, non-winning scores");
            assertEquals(first, second);
        }

        private void assertFinalWinTotals(final double[] expected) {
            final int[] ranks = { 1, 2, 6, 7 };
            final Function<Competitor, Double> prepared = leaderboard.getScoringScheme()
                    .prepareNetPoints((RegattaLeaderboardImpl) leaderboard, leaderboard.getRaceColumns(), AFTER).get();
            for (int i = 0; i < ranks.length; i++) {
                assertEquals(expected[i], leaderboard.getNetPoints(competitor(ranks[i]), AFTER), TOLERANCE,
                        "Final wins, including manually entered carry exactly once, for q" + ranks[i]);
                assertEquals(expected[i], prepared.apply(competitor(ranks[i])), TOLERANCE,
                        "Prepared displayed Final wins for q" + ranks[i]);
            }
        }

        private void assertOverallOrder(final int[] firstTen) {
            final List<Competitor> expected = competitors(firstTen);
            expected.addAll(qualificationOrder.subList(/* fromIndex */ 10, qualificationOrder.size()));
            assertOrder(leaderboard, expected);
        }
    }

    /** Whole-field sorting and every ordered pair, including self and reverse comparisons, must agree. */
    private static void assertOrder(final Leaderboard leaderboard, final List<Competitor> expected) {
        final LeaderboardTotalRankComparator comparator = new LeaderboardTotalRankComparator(leaderboard, AFTER,
                leaderboard.getScoringScheme(), /* nullScoresAreBetter */ false, leaderboard.getRaceColumns(), /* cache */ null);
        assertAll(leaderboard.getName(),
                () -> assertEquals(expected, Util.asList(leaderboard.getCompetitorsFromBestToWorst(AFTER))),
                () -> {
                    for (int i = 0; i < expected.size(); i++) {
                        for (int j = 0; j < expected.size(); j++) {
                            assertEquals(Integer.signum(i - j), Integer.signum(comparator.compare(expected.get(i), expected.get(j))),
                                    expected.get(i).getName() + " versus " + expected.get(j).getName());
                        }
                    }
                });
    }
}
