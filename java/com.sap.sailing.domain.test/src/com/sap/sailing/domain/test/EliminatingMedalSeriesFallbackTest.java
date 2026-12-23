package com.sap.sailing.domain.test;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.DomainFactory;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.base.RaceColumnInSeries;
import com.sap.sailing.domain.base.Regatta;
import com.sap.sailing.domain.base.impl.FleetImpl;
import com.sap.sailing.domain.base.impl.SeriesImpl;
import com.sap.sailing.domain.common.ScoringSchemeType;
import com.sap.sailing.domain.leaderboard.Leaderboard;
import com.sap.sailing.domain.leaderboard.impl.LeaderboardTotalRankComparator;
import com.sap.sailing.domain.test.mock.MockedTrackedRaceWithStartTimeAndRanks;
import com.sap.sse.common.TimePoint;
import com.sap.sse.common.Util;
import com.sap.sse.common.Util.Pair;
import com.sap.sse.common.impl.MillisecondsTimePoint;

/**
 * Historical iQFOiL falls back to the preceding stage when either competitor has a
 * Medal result. The public tie callback must inspect both competitors, including
 * when one skipped a stage through promotion. Earlier promotion rules can mask a
 * broken callback in the complete preset, so check the callback and full ranking
 * independently, in both argument orders, using real regatta columns and scores.
 */
class EliminatingMedalSeriesFallbackTest extends LeaderboardScoringAndRankingTestBase {
    private static final TimePoint START = new MillisecondsTimePoint(/* millis */ 1000);
    private static final TimePoint AFTER = new MillisecondsTimePoint(/* millis */ 2000);

    @TestFactory
    Stream<DynamicTest> eitherCompetitorsMedalResultSelectsThePreviousStage() {
        return Stream.of(
                ScoringSchemeType.LOW_POINT_WITH_ELIMINATING_MEDAL_SERIES_PROMOTING_ONE_TO_FINAL_AND_TWO_TO_SEMIFINAL,
                ScoringSchemeType.LOW_POINT_WITH_ELIMINATING_MEDAL_SERIES_PROMOTING_TWO_TO_FINAL_AND_TWO_TO_SEMIFINAL)
                .map((final ScoringSchemeType type) -> DynamicTest.dynamicTest(type.name(), () -> {
                    final List<Competitor> competitors = createCompetitors(/* numberOfCompetitors */ 2);
                    final Competitor a = competitors.get(/* index */ 0);
                    final Competitor b = competitors.get(/* index */ 1);
                    final Regatta regatta = createRegatta(/* qualifying */ 2, new String[] { "Default" },
                            /* final */ 0, new String[] { "Default" }, /* medal */ true,
                            /* numberOfMedalRaces */ 1, "Asymmetric Medal evidence",
                            DomainFactory.INSTANCE.getOrCreateBoatClass("Fixture", /* typicallyStartsUpwind */ true),
                            DomainFactory.INSTANCE.createScoringScheme(type));
                    addUnsailedMedalSeries(regatta, "Semifinal");
                    addUnsailedMedalSeries(regatta, "Final");
                    final Leaderboard leaderboard = createLeaderboard(regatta, new int[0]);
                    final RaceColumn first = leaderboard.getRaceColumnByName("Q1");
                    final RaceColumn second = leaderboard.getRaceColumnByName("Q2");
                    final RaceColumn medal = leaderboard.getRaceColumnByName("M");
                    ((RaceColumnInSeries) medal).getSeries().setStartsWithZeroScore(true);
                    medal.setFactor(/* factor */ 1.0);
                    first.setTrackedRace(first.getFleets().iterator().next(),
                            new MockedTrackedRaceWithStartTimeAndRanks(START, competitors));
                    second.setTrackedRace(second.getFleets().iterator().next(),
                            new MockedTrackedRaceWithStartTimeAndRanks(START, competitors));
                    medal.setTrackedRace(medal.getFleets().iterator().next(),
                            new MockedTrackedRaceWithStartTimeAndRanks(START, Collections.singletonList(b)));
                    leaderboard.getScoreCorrection().correctScore(a, first, /* correctedScore */ 2.0);
                    leaderboard.getScoreCorrection().correctScore(a, second, /* correctedScore */ 2.0);
                    leaderboard.getScoreCorrection().correctScore(b, first, /* correctedScore */ 1.0);
                    leaderboard.getScoreCorrection().correctScore(b, second, /* correctedScore */ 4.0);
                    leaderboard.getScoreCorrection().correctScore(b, medal, /* correctedScore */ 4.0);
                    // Equal displayed totals, but Opening sums favor A (4 versus 5), whereas overall A8 favors B.
                    assertEquals(/* expected */ 4.0, leaderboard.getNetPoints(a, AFTER));
                    assertEquals(/* expected */ 4.0, leaderboard.getNetPoints(b, AFTER));
                    final Map<Competitor, Set<RaceColumn>> discards = new HashMap<>();
                    discards.put(a, Collections.emptySet());
                    discards.put(b, Collections.emptySet());
                    for (final boolean nullScoresAreBetter : new boolean[] { false, true }) {
                        assertEquals(/* expected */ -1, compareFallback(leaderboard, a, b, discards, nullScoresAreBetter));
                        assertEquals(/* expected */ 1, compareFallback(leaderboard, b, a, discards, nullScoresAreBetter));
                        final LeaderboardTotalRankComparator comparator = new LeaderboardTotalRankComparator(
                                leaderboard, AFTER, leaderboard.getScoringScheme(), nullScoresAreBetter,
                                leaderboard.getRaceColumns(), /* cache */ null);
                        assertEquals(/* expected */ -1, Integer.signum(comparator.compare(a, b)));
                        assertEquals(/* expected */ 1, Integer.signum(comparator.compare(b, a)));
                    }
                    assertEquals(Arrays.asList(a, b), Util.asList(leaderboard.getCompetitorsFromBestToWorst(AFTER)));
                }));
    }

    private int compareFallback(final Leaderboard leaderboard, final Competitor a, final Competitor b,
            final Map<Competitor, Set<RaceColumn>> discards, final boolean nullScoresAreBetter) {
        final Iterable<Pair<RaceColumn, Double>> firstScores = scores(leaderboard, a);
        final Iterable<Pair<RaceColumn, Double>> secondScores = scores(leaderboard, b);
        return Integer.signum(leaderboard.getScoringScheme().compareByBetterScore(a, firstScores::iterator,
                b, secondScores::iterator, leaderboard.getRaceColumns(), nullScoresAreBetter, AFTER, leaderboard,
                discards, (final Competitor competitor, final RaceColumn column) ->
                        leaderboard.getTotalPoints(competitor, column, AFTER), /* cache */ null));
    }

    private void addUnsailedMedalSeries(final Regatta regatta, final String name) {
        final SeriesImpl stage = new SeriesImpl(name, /* isMedal */ true, /* isFleetsCanRunInParallel */ true,
                Collections.singleton(new FleetImpl("Default")), Collections.singleton(name),
                /* trackedRegattaRegistry */ null);
        stage.setStartsWithZeroScore(true);
        regatta.addSeries(stage);
        series.add(stage);
    }

    private List<Pair<RaceColumn, Double>> scores(final Leaderboard leaderboard, final Competitor competitor) {
        final List<Pair<RaceColumn, Double>> result = new ArrayList<>();
        for (final RaceColumn column : leaderboard.getRaceColumns()) {
            final Double score = leaderboard.getTotalPoints(competitor, column, AFTER);
            if (score != null) {
                result.add(new Pair<>(column, score));
            }
        }
        return result;
    }
}
