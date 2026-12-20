package com.sap.sailing.domain.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;

import org.json.simple.JSONObject;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.CompetitorWithBoat;
import com.sap.sailing.domain.base.DomainFactory;
import com.sap.sailing.domain.base.Fleet;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.base.RaceColumnInSeries;
import com.sap.sailing.domain.base.Series;
import com.sap.sailing.domain.base.impl.FleetImpl;
import com.sap.sailing.domain.base.impl.RegattaImpl;
import com.sap.sailing.domain.base.impl.SeriesImpl;
import com.sap.sailing.domain.common.CompetitorRegistrationType;
import com.sap.sailing.domain.common.ScoringSchemeType;
import com.sap.sailing.domain.common.dto.LeaderboardDTO;
import com.sap.sailing.domain.common.dto.LeaderboardRowDTO;
import com.sap.sailing.domain.leaderboard.Leaderboard;
import com.sap.sailing.domain.leaderboard.ScoringScheme;
import com.sap.sailing.domain.leaderboard.impl.FlexibleLeaderboardImpl;
import com.sap.sailing.domain.leaderboard.impl.LeaderboardTotalRankComparator;
import com.sap.sailing.domain.leaderboard.impl.RegattaLeaderboardImpl;
import com.sap.sailing.domain.leaderboard.impl.ThresholdBasedResultDiscardingRuleImpl;
import com.sap.sailing.domain.ranking.OneDesignRankingMetric;
import com.sap.sse.common.TimePoint;
import com.sap.sse.common.Util;
import com.sap.sse.common.impl.MillisecondsTimePoint;

/**
 * Tests-first specification of SCL 2022 Notice of Race 11.4, 11.5.2–11.5.4 and Appendix A.
 * Q contains Opening places, not earned-win counts: Q1 supplies one bonus win. A two-win winner
 * takes first; everybody else uses Q plus Final points. Only while nobody has two wins does Q
 * break a points tie directly. Otherwise A8.1 precedes A8.2, both including Q and excluding the
 * original Opening races. The same distinction applies to live scoring and to a terminated Final.
 * <p>
 * Literal, adversarial expected comparisons distinguish these rules from the historical preset.
 * Each scenario runs with flagged and unflagged regatta carries and a flexible leaderboard.
 * Competitor names deliberately reverse Opening order so an accidental display fallback is visible.
 */
class SailingChampionsLeague2022ScoringTest extends AbstractLeaderboardTest {
    private static final TimePoint AFTER = new MillisecondsTimePoint(/* millis */ 20000);

    private static ScoringSchemeType candidateType() {
        return ScoringSchemeType.LOW_POINT_SAILING_CHAMPIONS_LEAGUE_2022;
    }

    @TestFactory
    Stream<DynamicTest> completedFinalIncludesQInA81BeforeLastRace() {
        return configurations("Vilamoura", fixture -> {
            fixture.enter(new double[][] { { 1, 3, 4, 4 }, { 2, 1, 3, 3 }, { 3, 2, 1, 1 }, { 4, 4, 2, 2 } });
            fixture.assertOrder(new int[] { 3, 2, 1, 4, 5, 6 });
            fixture.assertTotal(/* qualifier */ 1, /* expected */ 12);
            fixture.assertTotal(/* qualifier */ 4, /* expected */ 12);
        });
    }

    @TestFactory
    Stream<DynamicTest> liveFinalUsesOpeningRankBeforeA81() {
        return configurations("live Q tie", fixture -> {
            fixture.enter(new double[][] { { 1, 2, 2 }, { 2, 1, 4 }, { 3, 3, 3 }, { 4, 4, 1 } });
            fixture.assertBetter(/* better */ 3, /* worse */ 4);
            fixture.assertOrder(new int[] { 1, 2, 3, 4, 5, 6 });
            fixture.assertTotal(/* qualifier */ 3, /* expected */ 9);
            fixture.assertTotal(/* qualifier */ 4, /* expected */ 9);
        });
    }

    @TestFactory
    Stream<DynamicTest> anotherFinalistReachingTargetDisablesDirectOpeningTieBreak() {
        return configurations("event-wide target", fixture -> {
            fixture.enter(new double[][] { { 1, 2, 1 }, { 2, 1, 3 }, { 3, 3, 4 }, { 4, 4, 2 } });
            fixture.assertBetter(/* better */ 4, /* worse */ 3);
            fixture.assertTotal(/* qualifier */ 3, /* expected */ 10);
            fixture.assertTotal(/* qualifier */ 4, /* expected */ 10);
        });
    }

    @TestFactory
    Stream<DynamicTest> fullA82TraversesPastEqualLastFinalScores() {
        return configurations("earlier Final A8.2", fixture -> {
            fixture.enter(new double[][] { { 1, 2, 1 }, { 2, 3, 5 }, { 3, 2, 5 }, { 4, 1, 2 } });
            fixture.assertBetter(/* better */ 3, /* worse */ 2);
        });
    }

    @TestFactory
    Stream<DynamicTest> completedFinalNeverFallsBackToOriginalOpeningRaceScores() {
        return configurations("Final scope exhausted", fixture -> {
            fixture.enter(new double[][] { { 1, 1 }, { 2, 3 }, { 2, 3 }, { 4, 4 } });
            // Identical Final evidence is unresolved sportingly; reversed names, not Opening races, order display.
            fixture.assertBetter(/* better */ 3, /* worse */ 2);
        });
    }

    @TestFactory
    Stream<DynamicTest> twoWinsBeatLowerPointsAndQCountsOnlyOneBonus() {
        return configurations("target before sum", fixture -> {
            fixture.enter(new double[][] { { 1, 4, 3, 4 }, { 2, 2, 2, 2 }, { 3, 1, 4, 1 }, { 4, 3, 1, 3 } });
            fixture.assertBetter(/* better */ 3, /* worse */ 2);
            fixture.assertBetter(/* better */ 2, /* worse */ 4);
            fixture.assertTotal(/* qualifier */ 3, /* expected */ 9);
            fixture.assertTotal(/* qualifier */ 2, /* expected */ 8);
        });
    }

    @TestFactory
    Stream<DynamicTest> correctionsReopenLiveTiePolicyOnANewCalculation() {
        return configurations("correct winner", fixture -> {
            fixture.enter(new double[][] { { 1, 2, 1 }, { 2, 1, 3 }, { 3, 3, 4 }, { 4, 4, 2 } });
            fixture.assertBetter(/* better */ 4, /* worse */ 3);
            fixture.score(/* qualifier */ 1, "Final2", /* points */ 5);
            fixture.assertBetter(/* better */ 3, /* worse */ 4);
        });
    }

    @TestFactory
    Stream<DynamicTest> unsailedFinalAndNonFinalistsRetainOpeningScoring() {
        return configurations("Opening", fixture -> {
            fixture.assertOrder(new int[] { 1, 2, 3, 4, 5, 6 });
            fixture.score(/* qualifier */ 5, "Opening1", /* points */ 1);
            fixture.score(/* qualifier */ 5, "Opening2", /* points */ 4);
            fixture.score(/* qualifier */ 6, "Opening1", /* points */ 2);
            fixture.score(/* qualifier */ 6, "Opening2", /* points */ 3);
            fixture.assertBetter(/* better */ 5, /* worse */ 6);
            fixture.enter(new double[][] { { 1, 1 }, { 2, 2 }, { 3, 3 }, { 4, 4 } });
            fixture.assertBetter(/* better */ 5, /* worse */ 6);
            fixture.assertBetter(/* better */ 4, /* worse */ 5);
        });
    }

    @TestFactory
    Stream<DynamicTest> selectedPrefixDoesNotSeeAFutureWinner() {
        return configurations("prefix remains live", fixture -> {
            fixture.enter(new double[][] { { 1, 2, 2, 1 }, { 2, 1, 4, 2 }, { 3, 3, 3, 5 }, { 4, 4, 1, 5 } });
            fixture.assertBetter(/* better */ 4, /* worse */ 3);
            final List<RaceColumn> prefix = new ArrayList<>();
            for (final RaceColumn column : fixture.leaderboard.getRaceColumns()) {
                prefix.add(column);
                if (column.getName().equals("Final2")) {
                    break;
                }
            }
            final LeaderboardTotalRankComparator comparator = new LeaderboardTotalRankComparator(fixture.leaderboard, AFTER,
                    fixture.leaderboard.getScoringScheme(), /* nullScoresAreBetter */ false, prefix, /* cache */ null);
            assertTrue(comparator.compare(fixture.competitors.get(/* index */ 2), fixture.competitors.get(/* index */ 3)) < 0);
            assertTrue(comparator.compare(fixture.competitors.get(/* index */ 3), fixture.competitors.get(/* index */ 2)) > 0);
        });
    }

    @TestFactory
    Stream<DynamicTest> missingQ1DoesNotAwardABonusToQ2() {
        return configurations("only Q1 earns a bonus", fixture -> {
            fixture.enter(new double[][] { {}, { 2, 1 }, { 3, 3 }, { 4, 2 } });
            fixture.assertBetter(/* better */ 3, /* worse */ 4);
        });
    }

    @Test
    void openingDiscardsStayAuthoritativeWhileFinalHasNoExclusions() throws Exception {
        final Fixture fixture = new Fixture("flagged");
        final Series opening = ((RaceColumnInSeries) fixture.leaderboard.getRaceColumnByName("Opening1")).getSeries();
        opening.setResultDiscardingRule(new ThresholdBasedResultDiscardingRuleImpl(new int[] { 2 }));
        fixture.score(/* qualifier */ 5, "Opening1", /* points */ 1);
        fixture.score(/* qualifier */ 5, "Opening2", /* points */ 20);
        fixture.score(/* qualifier */ 6, "Opening1", /* points */ 2);
        fixture.score(/* qualifier */ 6, "Opening2", /* points */ 3);
        fixture.enter(new double[][] { { 1, 3, 4, 4 }, { 2, 1, 3, 3 }, { 3, 2, 1, 1 }, { 4, 4, 2, 2 } });
        fixture.assertBetter(/* better */ 5, /* worse */ 6);
        fixture.assertTotal(/* qualifier */ 5, /* expected */ 1);
        fixture.assertTotal(/* qualifier */ 1, /* expected */ 12);
    }

    @Test
    void contradictoryFinalSettingsAreRejected() throws Exception {
        final Fixture fixture = new Fixture("flagged");
        final RaceColumn finalColumn = fixture.leaderboard.getRaceColumnByName("Final1");
        final Series finals = ((RaceColumnInSeries) finalColumn).getSeries();
        finalColumn.setFactor(/* factor */ 2.0);
        assertThrows(IllegalArgumentException.class, () -> fixture.assertBetter(/* better */ 1, /* worse */ 2));
        finalColumn.setFactor(/* factor */ 1.0);
        finals.setResultDiscardingRule(new ThresholdBasedResultDiscardingRuleImpl(new int[] { 3 }));
        assertThrows(IllegalArgumentException.class, () -> fixture.assertBetter(/* better */ 1, /* worse */ 2));
        finals.setResultDiscardingRule(new ThresholdBasedResultDiscardingRuleImpl(new int[0]));
        finals.setStartsWithZeroScore(false);
        assertThrows(IllegalArgumentException.class, () -> fixture.assertBetter(/* better */ 1, /* worse */ 2));
    }

    @Test
    void schemeSurvivesSerializationAndRecreatesItsPolicy() throws Exception {
        final ScoringScheme original = DomainFactory.INSTANCE.createScoringScheme(candidateType());
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (final ObjectOutputStream output = new ObjectOutputStream(bytes)) {
            output.writeObject(original);
        }
        final ScoringScheme restored;
        try (final ObjectInputStream input = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            restored = (ScoringScheme) input.readObject();
        }
        assertEquals(candidateType(), restored.getType());
        final Fixture fixture = new Fixture("flagged");
        fixture.enter(new double[][] { { 1, 3, 4, 4 }, { 2, 1, 3, 3 }, { 3, 2, 1, 1 }, { 4, 4, 2, 2 } });
        final LeaderboardTotalRankComparator comparator = new LeaderboardTotalRankComparator(fixture.leaderboard, AFTER,
                restored, /* nullScoresAreBetter */ false, fixture.leaderboard.getRaceColumns(), /* cache */ null);
        assertTrue(comparator.compare(fixture.competitors.get(/* index */ 0), fixture.competitors.get(/* index */ 3)) < 0);
    }

    @TestFactory
    Stream<DynamicTest> viewerTotalsStayPointsRatherThanWins() {
        return configurations("viewer points", fixture -> {
            fixture.enter(new double[][] { { 1, 3, 4, 4 }, { 2, 1, 3, 3 }, { 3, 2, 1, 1 }, { 4, 4, 2, 2 } });
            final LeaderboardDTO dto = fixture.leaderboard.getLeaderboardDTO(AFTER, Collections.emptySet(),
                    /* addOverallDetails */ false, /* trackedRegattaRegistry */ null, DomainFactory.INSTANCE,
                    /* fillTotalPointsUncorrected */ false);
            final LeaderboardRowDTO row = dto.rows.values().stream().filter(candidate ->
                    candidate.competitor.getIdAsString().equals(fixture.competitors.get(/* index */ 0).getId().toString()))
                    .findFirst().get();
            assertEquals(/* expected */ 12.0, row.netPoints, /* delta */ 0.00000001);
            assertEquals(/* expected */ 1.0, row.fieldsByRaceColumnName.get("Opening place").netPoints, /* delta */ 0.00000001);
            assertEquals(/* expected */ 4.0, row.fieldsByRaceColumnName.get("Final3").netPoints, /* delta */ 0.00000001);
            row.fieldsByRaceColumnName.values().forEach(entry -> assertNull(entry.totalPointsUncorrected));
        });
    }

    @TestFactory
    Stream<DynamicTest> allCaptured2022PlacesAndTotalsMatchTheNewPreset() {
        return Stream.of("scl2022-vilamoura", "scl2022-travemuende").flatMap(resource ->
                Stream.of(/* reverseInsertionOrder */ false, /* reverseInsertionOrder */ true).map(reverse ->
                DynamicTest.dynamicTest(resource + " / reversed=" + reverse, () -> {
                    final ProductionScoringFixture fixture = new ProductionScoringFixture(resource, reverse,
                            candidateType());
                    final List<Competitor> ranked = Util.asList(fixture.leaderboard.getCompetitorsFromBestToWorst(fixture.timePoint));
                    for (final JSONObject row : ProductionScoringFixture.objects(fixture.data, "competitors")) {
                        assertEquals(((Number) row.get("expectedRank")).intValue(),
                                 ranked.indexOf(fixture.competitors.get(row.get("id"))) + 1, row.get("name").toString());
                        assertEquals(((Number) row.get("expectedTotal")).doubleValue(),
                                fixture.leaderboard.getNetPoints(fixture.competitors.get(row.get("id")), fixture.timePoint),
                                /* delta */ 0.00000001, row.get("name").toString());
                    }
                })));
    }

    private interface Scenario {
        void run(Fixture fixture) throws Exception;
    }

    private Stream<DynamicTest> configurations(final String name, final Scenario scenario) {
        return Stream.of("unflagged", "flagged", "flexible").map(configuration ->
                DynamicTest.dynamicTest(name + " / " + configuration, () -> scenario.run(new Fixture(configuration))));
    }

    private static class Fixture {
        private final List<Competitor> competitors = new ArrayList<>();
        private final Leaderboard leaderboard;

        private Fixture(final String configuration) throws Exception {
            for (int qualifier = 1; qualifier <= 6; qualifier++) {
                competitors.add(createCompetitorWithBoat("Club-" + (7 - qualifier)));
            }
            final String[] opening = { "Opening1", "Opening2" };
            final String[] finals = { "Opening place", "Final1", "Final2", "Final3", "Final4" };
            if (configuration.equals("flexible")) {
                final FlexibleLeaderboardImpl flexible = new FlexibleLeaderboardImpl("SCL specification",
                        new ThresholdBasedResultDiscardingRuleImpl(new int[0]),
                        DomainFactory.INSTANCE.createScoringScheme(candidateType()), /* courseArea */ null);
                for (final String name : opening) {
                    flexible.addRaceColumn(name, /* medalRace */ false);
                }
                for (final String name : finals) {
                    flexible.addRaceColumn(name, /* medalRace */ true);
                }
                leaderboard = flexible;
            } else {
                final Series qualification = series("Opening", /* medal */ false, opening);
                final Series finalSeries = series("Final", /* medal */ true, finals);
                finalSeries.setFirstColumnIsNonDiscardableCarryForward(configuration.equals("flagged"));
                final RegattaImpl regatta = new RegattaImpl("SCL specification",
                        DomainFactory.INSTANCE.getOrCreateBoatClass("J/70", /* typicallyStartsUpwind */ true),
                        /* canBoatsOfCompetitorsChangePerRace */ false, CompetitorRegistrationType.CLOSED,
                        /* startDate */ null, /* endDate */ null, Arrays.asList(qualification, finalSeries),
                        /* persistent */ false, DomainFactory.INSTANCE.createScoringScheme(candidateType()),
                        "scl-specification", /* courseArea */ null, OneDesignRankingMetric::new, /* registrationLinkSecret */ null);
                leaderboard = new RegattaLeaderboardImpl(regatta, new ThresholdBasedResultDiscardingRuleImpl(new int[0]));
            }
            for (final RaceColumn column : leaderboard.getRaceColumns()) {
                final Fleet fleet = Util.first(column.getFleets());
                column.enableCompetitorRegistrationOnRaceLog(fleet);
                for (int index = 0; index < (column.isMedalRace() ? 4 : 6); index++) {
                    column.registerCompetitor((CompetitorWithBoat) competitors.get(index), fleet);
                    if (!column.isMedalRace()) {
                        leaderboard.getScoreCorrection().correctScore(competitors.get(index), column, index + 1);
                    }
                }
            }
        }

        private static Series series(final String name, final boolean medal, final String[] columns) {
            final Series result = new SeriesImpl(name, medal, /* isFleetsCanRunInParallel */ false,
                    Collections.singletonList(new FleetImpl("Fleet")), Arrays.asList(columns), /* trackedRegattaRegistry */ null);
            result.setStartsWithZeroScore(medal);
            result.setResultDiscardingRule(new ThresholdBasedResultDiscardingRuleImpl(new int[0]));
            return result;
        }

        private void enter(final double[][] rows) {
            for (int row = 0; row < rows.length; row++) {
                for (int column = 0; column < rows[row].length; column++) {
                    score(row + 1, column == 0 ? "Opening place" : "Final" + column, rows[row][column]);
                }
            }
        }

        private void score(final int qualifier, final String column, final double points) {
            leaderboard.getScoreCorrection().correctScore(competitors.get(qualifier - 1), leaderboard.getRaceColumnByName(column), points);
        }

        private void assertBetter(final int better, final int worse) {
            final LeaderboardTotalRankComparator comparator = new LeaderboardTotalRankComparator(leaderboard, AFTER,
                    leaderboard.getScoringScheme(), /* nullScoresAreBetter */ false, leaderboard.getRaceColumns(), /* cache */ null);
            assertTrue(comparator.compare(competitors.get(better - 1), competitors.get(worse - 1)) < 0, better + " before " + worse);
            assertTrue(comparator.compare(competitors.get(worse - 1), competitors.get(better - 1)) > 0, "reversed comparison");
        }

        private void assertOrder(final int[] qualifiers) {
            final List<Competitor> expected = new ArrayList<>();
            for (final int qualifier : qualifiers) {
                expected.add(competitors.get(qualifier - 1));
            }
            assertEquals(expected, Util.asList(leaderboard.getCompetitorsFromBestToWorst(AFTER)));
            for (int first = 0; first < qualifiers.length; first++) {
                for (int second = first + 1; second < qualifiers.length; second++) {
                    assertBetter(qualifiers[first], qualifiers[second]);
                }
            }
        }

        private void assertTotal(final int qualifier, final double expected) {
            assertEquals(expected, leaderboard.getNetPoints(competitors.get(qualifier - 1), AFTER), /* delta */ 0.00000001);
        }
    }
}
