package com.sap.sailing.domain.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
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
import java.util.Optional;
import java.util.stream.Stream;

import org.junit.jupiter.api.DynamicTest;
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
import com.sap.sailing.domain.common.MaxPointsReason;
import com.sap.sailing.domain.common.ScoringSchemeType;
import com.sap.sailing.domain.common.dto.LeaderboardDTO;
import com.sap.sailing.domain.common.dto.LeaderboardRowDTO;
import com.sap.sailing.domain.leaderboard.Leaderboard;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingPolicyContext;
import com.sap.sailing.domain.leaderboard.ScoringScheme;
import com.sap.sailing.domain.leaderboard.impl.FlexibleLeaderboardImpl;
import com.sap.sailing.domain.leaderboard.impl.IndependentRankingResult.QualificationTiePolicy;
import com.sap.sailing.domain.leaderboard.impl.LeaderboardTotalRankComparator;
import com.sap.sailing.domain.leaderboard.impl.LowPointReducedPointsDinghy;
import com.sap.sailing.domain.leaderboard.impl.RegattaLeaderboardImpl;
import com.sap.sailing.domain.leaderboard.impl.ThresholdBasedResultDiscardingRuleImpl;
import com.sap.sailing.domain.ranking.OneDesignRankingMetric;
import com.sap.sailing.domain.test.mock.MockedTrackedRaceWithStartTimeAndRanks;
import com.sap.sse.common.TimePoint;
import com.sap.sse.common.Util;
import com.sap.sse.common.impl.MillisecondsTimePoint;

/**
 * Sporting examples for reduced-points dinghy Finals: entered carry plus two races, with three
 * deliberately different tie procedures. Expected orders are literal, not calculated by another
 * copy of the production algorithm. The Kiel examples remove only the two artificial offsets
 * confirmed by Axel on 11 November 2026; these are pair regressions, not a full historical migration.
 * Reversed competitor names expose accidental display fallbacks. Every complete-order assertion
 * checks both comparator directions and self-comparisons across the entire six-competitor field.
 */
class ReducedPointsDinghyScoringTest extends AbstractLeaderboardTest {
    private static final TimePoint AFTER = new MillisecondsTimePoint(/* millis */ 20000);
    private static final String[] VARIANTS = { "FINALS_A8", "FINALS_SUM_THEN_A8", "FINALS_A82_ONLY" };

    private static ScoringSchemeType type(final String variant) {
        return ScoringSchemeType.valueOf("LOW_POINT_REDUCED_POINTS_DINGHY_" + variant);
    }

    @TestFactory
    Stream<DynamicTest> threeWayExampleDistinguishesEveryPolicy() {
        return configurations((fixture, variant) -> {
            fixture.enter(new double[][] { { 12, 1, 7 }, { 14, 2, 4 }, { 13, 4, 3 } });
            fixture.assertOrder(variant.equals(VARIANTS[0]) ? new int[] { 1, 2, 3, 4, 5, 6 }
                    : variant.equals(VARIANTS[1]) ? new int[] { 2, 3, 1, 4, 5, 6 } : new int[] { 3, 2, 1, 4, 5, 6 });
            for (int competitor = 1; competitor <= 3; competitor++) {
                fixture.assertTotal(competitor, /* expected */ 20);
            }
        });
    }

    @TestFactory
    Stream<DynamicTest> overallTotalPrecedesEveryFinalsTieRule() {
        return configurations((fixture, variant) -> {
            fixture.enter(new double[][] { { 10, 1, 7 }, { 11, 3, 3 }, { 30, 1, 1 } });
            fixture.assertOrder(new int[] { 2, 1, 3, 4, 5, 6 });
        });
    }

    @TestFactory
    Stream<DynamicTest> finalsA82PrecedesBetterQualificationA81() {
        return configurations((fixture, variant) -> {
            fixture.qualification(/* competitor */ 1, new double[] { 1, 4, 5 });
            fixture.qualification(/* competitor */ 2, new double[] { 2, 3, 5 });
            fixture.enter(new double[][] { { 10, 2, 4 }, { 10, 4, 2 }, { 30, 5, 5 } });
            fixture.assertOrder(new int[] { 2, 1, 3, 4, 5, 6 });
        });
    }

    @TestFactory
    Stream<DynamicTest> exhaustedFinalsUseIndependentQualificationTotalBeforeBestRace() {
        return configurations((fixture, variant) -> {
            fixture.qualification(/* competitor */ 1, new double[] { 1, 7, 7 });
            fixture.qualification(/* competitor */ 2, new double[] { 4, 4, 4 });
            fixture.enter(new double[][] { { 10, 2, 4 }, { 10, 2, 4 }, { 30, 5, 5 } });
            fixture.assertOrder(new int[] { 2, 1, 3, 4, 5, 6 });
        });
    }

    @TestFactory
    Stream<DynamicTest> qualificationRemainsFullA8EvenForFinalsA82Variant() {
        return configurations((fixture, variant) -> {
            fixture.qualification(/* competitor */ 1, new double[] { 1, 4, 5 });
            fixture.qualification(/* competitor */ 2, new double[] { 4, 4, 2 });
            fixture.enter(new double[][] { { 10, 2, 4 }, { 10, 2, 4 }, { 30, 5, 5 } });
            fixture.assertOrder(new int[] { 1, 2, 3, 4, 5, 6 });
        });
    }

    @TestFactory
    Stream<DynamicTest> qualificationAndNonFinalistsKeepConfiguredDiscards() {
        return regattaConfigurations((fixture, variant) -> {
            fixture.qualification.setResultDiscardingRule(new ThresholdBasedResultDiscardingRuleImpl(new int[] { 3 }));
            fixture.qualification(/* competitor */ 1, new double[] { 1, 3, 30 });
            fixture.qualification(/* competitor */ 2, new double[] { 2, 3, 4 });
            fixture.qualification(/* competitor */ 4, new double[] { 1, 3, 30 });
            fixture.qualification(/* competitor */ 5, new double[] { 2, 3, 4 });
            fixture.enter(new double[][] { { 10, 2, 4 }, { 10, 2, 4 }, { 30, 5, 5 } });
            fixture.assertOrder(new int[] { 1, 2, 3, 4, 5, 6 });
            fixture.assertTotal(/* competitor */ 1, /* expected */ 16);
            fixture.assertTotal(/* competitor */ 4, /* expected */ 4);
        });
    }

    @TestFactory
    Stream<DynamicTest> qualificationA82IncludesDiscardedRaceWhenCountingScoresTie() {
        return regattaConfigurations((fixture, variant) -> {
            fixture.qualification.setResultDiscardingRule(new ThresholdBasedResultDiscardingRuleImpl(new int[] { 3 }));
            fixture.qualification(/* competitor */ 1, new double[] { 1, 2, 8 });
            fixture.qualification(/* competitor */ 2, new double[] { 1, 2, 9 });
            fixture.enter(new double[][] { { 10, 2, 4 }, { 10, 2, 4 }, { 30, 5, 5 } });
            fixture.assertOrder(new int[] { 1, 2, 3, 4, 5, 6 });
        });
    }

    @TestFactory
    Stream<DynamicTest> carryIsNotRecomputedAndCannotEnterFinalsA81() {
        return configurations((fixture, variant) -> {
            fixture.enter(new double[][] { { 1, 4, 4 }, { 3, 2, 4 }, { 30, 5, 5 } });
            fixture.assertOrder(new int[] { 2, 1, 3, 4, 5, 6 });
            fixture.assertTotal(/* competitor */ 1, /* expected */ 9);
            fixture.assertTotal(/* competitor */ 2, /* expected */ 9);
        });
    }

    @TestFactory
    Stream<DynamicTest> unsailedAndCarryOnlyAndOneFinalViews() {
        return configurations((fixture, variant) -> {
            fixture.assertOrder(new int[] { 1, 2, 3, 4, 5, 6 });
            fixture.enter(new double[][] { { 10 }, { 10 }, { 10 } });
            fixture.assertOrder(new int[] { 1, 2, 3, 4, 5, 6 });
            fixture.enter(new double[][] { { 10, 3 }, { 10, 2 }, { 10, 1 } });
            fixture.assertOrder(new int[] { 3, 2, 1, 4, 5, 6 });
        });
    }

    @TestFactory
    Stream<DynamicTest> prefixIgnoresFutureFinalsAndCorrectionsRecalculate() {
        return configurations((fixture, variant) -> {
            fixture.enter(new double[][] { { 10, 3, 1 }, { 10, 2, 5 }, { 10, 1, 8 } });
            fixture.assertOrder(new int[] { 1, 2, 3, 4, 5, 6 });
            final List<RaceColumn> prefix = Util.asList(fixture.leaderboard.getRaceColumns());
            prefix.remove(prefix.size() - 1);
            fixture.assertOrder(new int[] { 3, 2, 1, 4, 5, 6 }, prefix);
            fixture.score(/* competitor */ 1, "Second Final", /* points */ 9);
            fixture.assertOrder(new int[] { 2, 3, 1, 4, 5, 6 });
        });
    }

    @TestFactory
    Stream<DynamicTest> partialScoresDoNotMoveUnscoredAssignedFinalistBelowNonFinalists() {
        return configurations((fixture, variant) -> {
            fixture.enter(new double[][] { { 10, 3 }, { 10, 2 } });
            fixture.assertOrder(new int[] { 2, 1, 3, 4, 5, 6 });
            fixture.score(/* competitor */ 3, "Reduced points", /* points */ 10);
            fixture.score(/* competitor */ 3, "First Final", /* points */ 1);
            fixture.assertOrder(new int[] { 3, 2, 1, 4, 5, 6 });
        });
    }

    @TestFactory
    Stream<DynamicTest> missingFinalsRemainAttachedToTheirRaceColumns() {
        return configurations((fixture, variant) -> {
            fixture.enter(new double[][] { { 10, 1 }, { 10 }, { 30, 5, 5 } });
            fixture.score(/* competitor */ 2, "Second Final", /* points */ 1);
            fixture.assertOrder(new int[] { 2, 1, 3, 4, 5, 6 });
            final LeaderboardTotalRankComparator missingBetter = new LeaderboardTotalRankComparator(fixture.leaderboard,
                    AFTER, fixture.leaderboard.getScoringScheme(), /* nullScoresAreBetter */ true,
                    fixture.leaderboard.getRaceColumns(), /* cache */ null);
            assertTrue(missingBetter.compare(fixture.competitors.get(/* index */ 0), fixture.competitors.get(/* index */ 1)) < 0);
        });
    }

    @TestFactory
    Stream<DynamicTest> liveSecondFinalChangesDisappearsAndReenters() {
        return Stream.of(/* tracked */ false, /* tracked */ true).flatMap(tracked -> regattaConfigurations((fixture, variant) -> {
            fixture.enter(new double[][] { { 10, 1 }, { 10, 2 }, { 10, 3 } });
            fixture.assertOrder(new int[] { 1, 2, 3, 4, 5, 6 });
            final int[][] snapshots = { { 3 }, { 3, 2 }, { 3, 2, 1 }, { 1, 3, 2 }, {}, { 2, 1, 3 } };
            final int[][] expected = {
                    { 1, 2, 3, 4, 5, 6 }, { 1, 3, 2, 4, 5, 6 },
                    variant.equals(VARIANTS[2]) ? new int[] { 3, 2, 1, 4, 5, 6 } : new int[] { 3, 1, 2, 4, 5, 6 },
                    { 1, 3, 2, 4, 5, 6 }, { 1, 2, 3, 4, 5, 6 }, { 2, 1, 3, 4, 5, 6 }
            };
            for (int snapshot = 0; snapshot < snapshots.length; snapshot++) {
                fixture.liveFinal(tracked, snapshots[snapshot]);
                fixture.assertOrder(expected[snapshot]);
            }
            if (tracked) {
                final TimePoint beforeSecondFinal = new MillisecondsTimePoint(/* millis */ 6000);
                assertEquals(fixture.competitors,
                        Util.asList(fixture.leaderboard.getCompetitorsFromBestToWorst(beforeSecondFinal)));
                fixture.assertTotal(/* competitor */ 1, /* expected */ 13);
                fixture.leaderboard.getScoreCorrection().setMaxPointsReason(fixture.competitors.get(/* index */ 0),
                        fixture.leaderboard.getRaceColumnByName("Second Final"), MaxPointsReason.DNF);
                fixture.assertTotal(/* competitor */ 1, /* expected */ 15);
            }
        }).map(test -> DynamicTest.dynamicTest(test.getDisplayName() + " / " + (tracked ? "tracked" : "manual"), test.getExecutable())));
    }

    @TestFactory
    Stream<DynamicTest> qualificationOnlyPrefixIgnoresCarryAndFutureAssignments() {
        return configurations((fixture, variant) -> {
            fixture.enter(new double[][] { { 30, 5, 5 }, { 20, 3, 3 }, { 10, 1, 1 } });
            fixture.assertOrder(new int[] { 3, 2, 1, 4, 5, 6 });
            fixture.assertOrder(new int[] { 1, 2, 3, 4, 5, 6 },
                    Util.filter(fixture.leaderboard.getRaceColumns(), column -> !column.isMedalRace()));
            // Selecting F1/F2 alone must not rebind F1 as the carry just because the true carry was omitted.
            final List<RaceColumn> withoutCarry = Util.asList(fixture.leaderboard.getRaceColumns());
            withoutCarry.remove(fixture.leaderboard.getRaceColumnByName("Reduced points"));
            fixture.assertOrder(new int[] { 3, 2, 1, 4, 5, 6 }, withoutCarry);
        });
    }

    @TestFactory
    Stream<DynamicTest> qualificationWithIdenticalSportingEvidenceReachesStableDisplayOrder() {
        return configurations((fixture, variant) -> {
            fixture.qualification(/* competitor */ 1, new double[] { 2, 3, 4 });
            fixture.qualification(/* competitor */ 2, new double[] { 2, 3, 4 });
            fixture.enter(new double[][] { { 10, 2, 4 }, { 10, 2, 4 }, { 30, 5, 5 } });
            fixture.assertOrder(new int[] { 2, 1, 3, 4, 5, 6 });
        });
    }

    /** Runtime composition proof; these A8.2 Qualification combinations are not additional persisted presets. */
    @TestFactory
    Stream<DynamicTest> qualificationPolicyIsIndependentOfAllThreeFinalsPolicies() {
        return Arrays.stream(VARIANTS).flatMap(variant -> Arrays.stream(QualificationTiePolicy.values()).flatMap(qualification ->
                Stream.of("flagged", "unflagged", "flexible").map(configuration -> DynamicTest.dynamicTest(
                        variant + " / Qualification " + qualification + " / " + configuration, () -> {
                            final LowPointReducedPointsDinghy scheme = spy(new LowPointReducedPointsDinghy(type(variant)));
                            doAnswer(invocation -> Optional.of(scheme.createLeaderboardRankingPolicy(
                                    invocation.getArgument(/* index */ 0), qualification.getLeaderboardRankingPolicy())))
                                    .when(scheme).getLeaderboardRankingPolicy(any(LeaderboardRankingPolicyContext.class));
                            final Fixture fixture = new Fixture(scheme, configuration);
                            fixture.qualification(/* competitor */ 1, new double[] { 1, 4, 5 });
                            fixture.qualification(/* competitor */ 2, new double[] { 4, 4, 2 });
                            fixture.qualification(/* competitor */ 4, new double[] { 1, 4, 5 });
                            fixture.qualification(/* competitor */ 5, new double[] { 4, 4, 2 });
                            fixture.enter(new double[][] { { 10, 2, 4 }, { 10, 2, 4 }, { 30, 5, 5 } });
                            final boolean fullA8 = qualification == QualificationTiePolicy.A8;
                            fixture.assertOrder(fullA8 ? new int[] { 1, 2, 3, 4, 5, 6 } : new int[] { 2, 1, 3, 5, 4, 6 });
                            // Changing Qualification must not change any of the three decisive Finals procedures.
                            fixture.enter(new double[][] { { 12, 1, 7 }, { 14, 2, 4 }, { 13, 4, 3 } });
                            final int[] order = variant.equals(VARIANTS[0]) ? new int[] { 1, 2, 3, 4, 5, 6 }
                                    : variant.equals(VARIANTS[1]) ? new int[] { 2, 3, 1, 4, 5, 6 } : new int[] { 3, 2, 1, 4, 5, 6 };
                            if (!fullA8) {
                                order[3] = 5;
                                order[4] = 4;
                            }
                            fixture.assertOrder(order);
                        }))));
    }

    @TestFactory
    Stream<DynamicTest> qualificationSpansStructuralSeriesWithoutFlatteningTheirDiscardPools() {
        return Arrays.stream(VARIANTS).map(variant -> DynamicTest.dynamicTest(variant, () -> {
            final Fixture fixture = new Fixture(type(variant), "split");
            fixture.qualification.setResultDiscardingRule(new ThresholdBasedResultDiscardingRuleImpl(new int[] { 2 }));
            final Series elimination = ((RaceColumnInSeries) fixture.leaderboard.getRaceColumnByName("Q3")).getSeries();
            elimination.setResultDiscardingRule(new ThresholdBasedResultDiscardingRuleImpl(new int[] { 2 }));
            fixture.qualification(/* competitor */ 1, new double[] { 1, 2, 8, 9 });
            fixture.qualification(/* competitor */ 2, new double[] { 3, 30, 5, 10 });
            fixture.qualification(/* competitor */ 4, new double[] { 1, 2, 8, 9 });
            fixture.qualification(/* competitor */ 5, new double[] { 3, 30, 5, 10 });
            fixture.enter(new double[][] { { 10, 2, 4 }, { 10, 2, 4 }, { 30, 5, 5 } });
            fixture.assertOrder(new int[] { 2, 1, 3, 5, 4, 6 });
            fixture.assertTotal(/* competitor */ 4, /* expected */ 9);
            fixture.assertTotal(/* competitor */ 5, /* expected */ 8);
        }));
    }

    @TestFactory
    Stream<DynamicTest> kielWomenWithoutCarryEpsilon() {
        return configurations((fixture, variant) -> {
            // Steinlein/Bartelheimer [9,1], Schmidt/Schmidt [5,4]; CFM 25.00001 becomes 25.
            fixture.enter(new double[][] { { 24, 9, 1 }, { 25, 5, 4 }, { 40, 8, 8 } });
            fixture.assertOrder(variant.equals(VARIANTS[1]) ? new int[] { 2, 1, 3, 4, 5, 6 }
                    : new int[] { 1, 2, 3, 4, 5, 6 });
            fixture.assertTotal(/* competitor */ 1, /* expected */ 34);
            fixture.assertTotal(/* competitor */ 2, /* expected */ 34);
        });
    }

    @TestFactory
    Stream<DynamicTest> kielMenWithoutSecondFinalEpsilon() {
        return configurations((fixture, variant) -> {
            // Rual/Amoros [4,8], Butowski/Glogowski [5,5]; MR2 5.001 becomes 5.
            fixture.enter(new double[][] { { 15, 4, 8 }, { 17, 5, 5 }, { 40, 8, 8 } });
            fixture.assertOrder(variant.equals(VARIANTS[0]) ? new int[] { 1, 2, 3, 4, 5, 6 }
                    : new int[] { 2, 1, 3, 4, 5, 6 });
            fixture.assertTotal(/* competitor */ 1, /* expected */ 27);
            fixture.assertTotal(/* competitor */ 2, /* expected */ 27);
        });
    }

    @TestFactory
    Stream<DynamicTest> viewerKeepsOrdinaryPointsAndCarryCells() {
        return configurations((fixture, variant) -> {
            fixture.enter(new double[][] { { 12, 1, 7 }, { 14, 2, 4 }, { 13, 4, 3 } });
            final LeaderboardDTO dto = fixture.leaderboard.getLeaderboardDTO(AFTER, Collections.emptySet(),
                    /* addOverallDetails */ false, /* trackedRegattaRegistry */ null, DomainFactory.INSTANCE,
                    /* fillTotalPointsUncorrected */ false);
            final LeaderboardRowDTO row = dto.rows.values().stream().filter(candidate -> candidate.competitor.getIdAsString()
                    .equals(fixture.competitors.get(/* index */ 0).getId().toString())).findFirst().get();
            assertEquals(/* expected */ 20.0, row.netPoints, /* delta */ 0.00000001);
            assertEquals(/* expected */ 12.0, row.fieldsByRaceColumnName.get("Reduced points").netPoints, /* delta */ 0.00000001);
            assertEquals(/* expected */ 7.0, row.fieldsByRaceColumnName.get("Second Final").netPoints, /* delta */ 0.00000001);
            row.fieldsByRaceColumnName.values().forEach(entry -> assertNull(entry.totalPointsUncorrected));
        });
    }

    @TestFactory
    Stream<DynamicTest> contradictoryFinalSettingsAreRejected() {
        return regattaConfigurations((fixture, variant) -> {
            final RaceColumn column = fixture.leaderboard.getRaceColumnByName("First Final");
            final Series finals = ((RaceColumnInSeries) column).getSeries();
            column.setFactor(/* factor */ 2.0);
            assertThrows(IllegalArgumentException.class, () -> fixture.comparator(fixture.leaderboard.getRaceColumns()));
            column.setFactor(/* factor */ 1.0);
            finals.setResultDiscardingRule(new ThresholdBasedResultDiscardingRuleImpl(new int[] { 3 }));
            assertThrows(IllegalArgumentException.class, () -> fixture.comparator(fixture.leaderboard.getRaceColumns()));
            finals.setResultDiscardingRule(new ThresholdBasedResultDiscardingRuleImpl(new int[0]));
            finals.setStartsWithZeroScore(false);
            assertThrows(IllegalArgumentException.class, () -> fixture.comparator(fixture.leaderboard.getRaceColumns()));
        });
    }

    @TestFactory
    Stream<DynamicTest> implicitFinalFactorsAreOneAndQualificationFactorsRemainAuthoritative() {
        return configurations((fixture, variant) -> {
            for (final RaceColumn column : fixture.leaderboard.getRaceColumns()) {
                if (column.isMedalRace()) {
                    column.setFactor(/* factor */ null);
                }
            }
            fixture.leaderboard.getRaceColumnByName("Q1").setFactor(/* factor */ 2.0);
            fixture.qualification(/* competitor */ 1, new double[] { 5, 1, 1 });
            fixture.qualification(/* competitor */ 2, new double[] { 1, 4, 4 });
            fixture.enter(new double[][] { { 10, 2, 4 }, { 10, 2, 4 }, { 30, 5, 5 } });
            fixture.assertOrder(new int[] { 2, 1, 3, 4, 5, 6 });
            fixture.assertTotal(/* competitor */ 1, /* expected */ 16);
            fixture.assertTotal(/* competitor */ 4, /* expected */ 16);
        });
    }

    @TestFactory
    Stream<DynamicTest> serializationRetainsVariantAndRebuildsPolicy() {
        return configurations((fixture, variant) -> {
            final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (final ObjectOutputStream output = new ObjectOutputStream(bytes)) {
                output.writeObject(fixture.leaderboard.getScoringScheme());
            }
            final ScoringScheme restored;
            try (final ObjectInputStream input = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
                restored = (ScoringScheme) input.readObject();
            }
            assertEquals(type(variant), restored.getType());
            fixture.enter(new double[][] { { 12, 1, 7 }, { 14, 2, 4 }, { 13, 4, 3 } });
            final LeaderboardTotalRankComparator comparator = new LeaderboardTotalRankComparator(fixture.leaderboard,
                    AFTER, restored, /* nullScoresAreBetter */ false, fixture.leaderboard.getRaceColumns(), /* cache */ null);
            final List<Competitor> ranked = new ArrayList<>(fixture.competitors);
            ranked.sort(comparator);
            assertEquals(fixture.competitors.get(variant.equals(VARIANTS[0]) ? 0 : variant.equals(VARIANTS[1]) ? 1 : 2),
                    ranked.get(/* index */ 0));
        });
    }

    private interface Scenario {
        void run(Fixture fixture, String variant) throws Exception;
    }

    private Stream<DynamicTest> configurations(final Scenario scenario) {
        return configurations(scenario, new String[] { "flagged", "unflagged", "flexible" });
    }

    private Stream<DynamicTest> regattaConfigurations(final Scenario scenario) {
        return configurations(scenario, new String[] { "flagged", "unflagged" });
    }

    private Stream<DynamicTest> configurations(final Scenario scenario, final String[] configurations) {
        return Arrays.stream(VARIANTS).flatMap(variant -> Arrays.stream(configurations).map(configuration ->
                DynamicTest.dynamicTest(variant + " / " + configuration,
                        () -> scenario.run(new Fixture(type(variant), configuration), variant))));
    }

    private static class Fixture {
        private final List<Competitor> competitors = new ArrayList<>();
        private final Leaderboard leaderboard;
        private final Series qualification;

        private Fixture(final ScoringSchemeType type, final String configuration) throws Exception {
            this(DomainFactory.INSTANCE.createScoringScheme(type), configuration);
        }

        private Fixture(final ScoringScheme scheme, final String configuration) throws Exception {
            for (int index = 1; index <= 6; index++) {
                competitors.add(createCompetitorWithBoat("Dinghy-" + (7 - index)));
            }
            final String[] opening = configuration.equals("split") ? new String[] { "Q1", "Q2" } : new String[] { "Q1", "Q2", "Q3" };
            final String[] finals = { "Reduced points", "First Final", "Second Final" };
            qualification = series("Qualification", /* medal */ false, opening);
            if (configuration.equals("flexible")) {
                final FlexibleLeaderboardImpl flexible = new FlexibleLeaderboardImpl("Dinghy specification",
                        new ThresholdBasedResultDiscardingRuleImpl(new int[0]),
                        scheme, /* courseArea */ null);
                for (final String name : opening) {
                    flexible.addRaceColumn(name, /* medalRace */ false);
                }
                for (final String name : finals) {
                    flexible.addRaceColumn(name, /* medalRace */ true).setFactor(/* factor */ 1.0);
                }
                leaderboard = flexible;
            } else {
                final Series finalSeries = series("Finals", /* medal */ true, finals);
                finalSeries.setFirstColumnIsNonDiscardableCarryForward(configuration.equals("flagged"));
                final List<Series> series = new ArrayList<>();
                series.add(qualification);
                if (configuration.equals("split")) {
                    series.add(series("Elimination", /* medal */ false, new String[] { "Q3", "Q4" }));
                }
                series.add(finalSeries);
                final RegattaImpl regatta = new RegattaImpl("Dinghy specification",
                        DomainFactory.INSTANCE.getOrCreateBoatClass("49er", /* typicallyStartsUpwind */ true),
                        /* canBoatsOfCompetitorsChangePerRace */ false, CompetitorRegistrationType.CLOSED,
                        /* startDate */ null, /* endDate */ null, series,
                        /* persistent */ false, scheme,
                        "dinghy-specification", /* courseArea */ null, OneDesignRankingMetric::new, /* registrationLinkSecret */ null);
                leaderboard = new RegattaLeaderboardImpl(regatta, new ThresholdBasedResultDiscardingRuleImpl(new int[0]));
            }
            for (final RaceColumn column : leaderboard.getRaceColumns()) {
                if (column.isMedalRace()) {
                    column.setFactor(/* factor */ 1.0);
                }
                final Fleet fleet = Util.first(column.getFleets());
                column.enableCompetitorRegistrationOnRaceLog(fleet);
                for (int index = 0; index < (column.isMedalRace() ? 3 : 6); index++) {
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
            final String[] columns = { "Reduced points", "First Final", "Second Final" };
            for (int row = 0; row < rows.length; row++) {
                for (int column = 0; column < rows[row].length; column++) {
                    score(row + 1, columns[column], rows[row][column]);
                }
            }
        }

        private void qualification(final int competitor, final double[] scores) {
            for (int column = 0; column < scores.length; column++) {
                score(competitor, "Q" + (column + 1), scores[column]);
            }
        }

        private void score(final int competitor, final String column, final double points) {
            leaderboard.getScoreCorrection().correctScore(competitors.get(competitor - 1), leaderboard.getRaceColumnByName(column), points);
        }

        private void liveFinal(final boolean tracked, final int[] provisionalOrder) {
            final RaceColumn column = leaderboard.getRaceColumnByName("Second Final");
            final List<Competitor> scored = new ArrayList<>();
            for (final int competitor : provisionalOrder) {
                scored.add(competitors.get(competitor - 1));
            }
            if (tracked) {
                final List<Competitor> participants = competitors.subList(/* fromIndex */ 0, /* toIndex */ 3);
                final List<Competitor> raceOrder = new ArrayList<>(scored);
                for (final Competitor participant : participants) {
                    if (!raceOrder.contains(participant)) {
                        raceOrder.add(participant);
                    }
                }
                final MockedTrackedRaceWithStartTimeAndRanks race = spy(new MockedTrackedRaceWithStartTimeAndRanks(
                        new MillisecondsTimePoint(/* millis */ 7000), raceOrder));
                doReturn(/* toBeReturned */ true).when(race).isLive(AFTER);
                for (final Competitor participant : participants) {
                    final int rank = scored.indexOf(participant) + 1;
                    doReturn(rank).when(race).getRank(participant);
                    doReturn(rank).when(race).getRank(eq(participant), eq(AFTER), any());
                }
                column.setTrackedRace(Util.first(column.getFleets()), race);
                assertTrue(race.isLive(AFTER));
                assertNull(race.getFinishedTime());
                assertNull(race.getFinishingTime());
            } else {
                for (final Competitor competitor : competitors) {
                    leaderboard.getScoreCorrection().uncorrectScore(competitor, column);
                }
                for (int place = 0; place < scored.size(); place++) {
                    leaderboard.getScoreCorrection().correctScore(scored.get(place), column, place + 1);
                }
            }
            for (final Competitor competitor : competitors) {
                final int place = scored.indexOf(competitor);
                assertEquals(place < 0 ? null : (double) (place + 1), leaderboard.getTotalPoints(competitor, column, AFTER));
                assertEquals(MaxPointsReason.NONE, leaderboard.getMaxPointsReason(competitor, column, AFTER));
            }
        }

        private LeaderboardTotalRankComparator comparator(final Iterable<RaceColumn> columns) {
            return new LeaderboardTotalRankComparator(leaderboard, AFTER, leaderboard.getScoringScheme(),
                    /* nullScoresAreBetter */ false, columns, /* cache */ null);
        }

        private void assertOrder(final int[] order) {
            assertOrder(order, leaderboard.getRaceColumns());
            final List<Competitor> expected = new ArrayList<>();
            for (final int index : order) {
                expected.add(competitors.get(index - 1));
            }
            assertEquals(expected, Util.asList(leaderboard.getCompetitorsFromBestToWorst(AFTER)));
        }

        private void assertOrder(final int[] order, final Iterable<RaceColumn> columns) {
            final LeaderboardTotalRankComparator comparator = comparator(columns);
            for (int first = 0; first < order.length; first++) {
                for (int second = 0; second < order.length; second++) {
                    assertEquals(Integer.signum(first - second), Integer.signum(comparator.compare(
                            competitors.get(order[first] - 1), competitors.get(order[second] - 1))),
                            "positions " + first + "/" + second);
                }
            }
        }

        private void assertTotal(final int competitor, final double expected) {
            assertEquals(expected, leaderboard.getNetPoints(competitors.get(competitor - 1), AFTER), /* delta */ 0.00000001);
        }
    }
}
