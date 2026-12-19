package com.sap.sailing.domain.test;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.CompetitorWithBoat;
import com.sap.sailing.domain.base.DomainFactory;
import com.sap.sailing.domain.base.Fleet;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.base.Regatta;
import com.sap.sailing.domain.base.Series;
import com.sap.sailing.domain.base.impl.FleetImpl;
import com.sap.sailing.domain.base.impl.RaceColumnInSeriesImpl;
import com.sap.sailing.domain.base.impl.RegattaImpl;
import com.sap.sailing.domain.base.impl.SeriesImpl;
import com.sap.sailing.domain.common.CompetitorRegistrationType;
import com.sap.sailing.domain.common.MaxPointsReason;
import com.sap.sailing.domain.common.ScoringSchemeType;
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
 * Semifinalist when the Final has not been sailed.
 * <p>
 * {@link #createCandidateScheme()} deliberately selects the closest existing win-based production preset until the
 * new composed scheme exists. Failures here describe the new format's missing behavior, not a request to change the
 * historical preset. Switch that one factory when implementing #6218. These tests are active: no disabled cases,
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

    /**
     * Temporary production endpoint for this tests-first checkpoint. This preset already implements win totals and
     * reverse Medal-race comparison, making its remaining gaps observable. It is not the delivered #6218 scheme.
     */
    private static ScoringScheme createCandidateScheme() {
        return DomainFactory.INSTANCE.createScoringScheme(ScoringSchemeType.LOW_POINT_FIRST_TO_WIN_THREE_RACES);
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
            for (int rank = 1; rank <= 20; rank++) {
                qualificationOrder.add(createCompetitorWithBoat(String.format("Name-%02d (q%02d)", 21 - rank, rank)));
            }
            final Series opening = createSeries("Qualification", /* medal */ false, "Q1", "Q2", "Q3", "Q4", "Q5", "Q6");
            final Series quarterfinal = createSeries("Quarterfinal", /* medal */ true, "QF");
            final Series semifinal = createSeries("Semifinal", /* medal */ true, "SF");
            final Series finalSeries = createSeries("Final", /* medal */ true, "Carry", "F1", "F2", "F3");
            finalSeries.setFirstColumnIsNonDiscardableCarryForward(true);
            final Regatta regatta = new RegattaImpl("#6218 tie specification",
                    DomainFactory.INSTANCE.getOrCreateBoatClass("Formula Kite", /* typicallyStartsUpwind */ true),
                    /* canBoatsOfCompetitorsChangePerRace */ false, CompetitorRegistrationType.CLOSED,
                    /* startDate */ null, /* endDate */ null, Arrays.asList(opening, quarterfinal, semifinal, finalSeries),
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
            double result = rank;
            if (decision != QualificationDecision.POINTS && (rank == k || rank == k + 1)) {
                final int[] better = decision == QualificationDecision.A8_1
                        ? new int[] { k - 2, k, k + 1, k + 2, k + 3, 20 }
                        : new int[] { k, k - 1, k + 1, k + 2, k + 2, 20 };
                final int[] worse = decision == QualificationDecision.A8_1
                        ? new int[] { k - 1, k, k + 1, k + 1, k + 3, 20 }
                        : new int[] { k - 1, k, k + 1, k + 2, k + 2, 20 };
                result = (rank == k ? better : worse)[race - 1];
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
            for (int i = 0; i < ranks.length; i++) {
                assertEquals(expected[i], leaderboard.getNetPoints(competitor(ranks[i]), AFTER), TOLERANCE,
                        "Final wins, including manually entered carry exactly once, for q" + ranks[i]);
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
