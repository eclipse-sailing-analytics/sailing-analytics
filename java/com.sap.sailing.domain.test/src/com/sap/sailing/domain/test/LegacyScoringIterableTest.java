package com.sap.sailing.domain.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.mockito.invocation.InvocationOnMock;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.base.RaceColumnInSeries;
import com.sap.sailing.domain.base.Series;
import com.sap.sailing.domain.leaderboard.ScoringScheme;
import com.sap.sailing.domain.leaderboard.impl.HighPointByWinsTiesLastlyBrokenByOtherLeaderboard;
import com.sap.sailing.domain.leaderboard.impl.HighPointExtremeSailingSeriesOverall;
import com.sap.sailing.domain.leaderboard.impl.LowPoint;
import com.sap.sailing.domain.leaderboard.impl.LowPointWithEliminatingMedalSeriesPromotingOneToFinalAndTwoToSemifinal;
import com.sap.sailing.domain.tracking.TrackedRace;
import com.sap.sse.common.Util;
import com.sap.sse.common.Util.Pair;

/**
 * Exercises historical callbacks through their iterable contract, independently of comparator preparation's
 * backing lists. Non-list inputs must preserve backward traversal, last-entry access and repeated observations
 * of converted Medal totals. The expected decisions distinguish these paths from forward traversal and from
 * accidentally including unscored later stages.
 */
class LegacyScoringIterableTest {
    @Test
    void ordinaryLastRaceWalksBackFromTheFinalEntryAndRetainsTheRemainingEntryOverride() {
        final ScoringScheme scheme = new LowPoint();
        final RaceColumn column = column();
        final List<Pair<RaceColumn, Double>> first = Arrays.asList(new Pair<>(column, /* b */ 1.0),
                new Pair<>(column, /* b */ 4.0), new Pair<>(column, /* b */ 9.0));
        final List<Pair<RaceColumn, Double>> second = Arrays.asList(new Pair<>(column, /* b */ 3.0),
                new Pair<>(column, /* b */ 2.0), new Pair<>(column, /* b */ 9.0));
        assertEquals(/* expected */ 1, lastRace(scheme, first, second, /* firstCompetitor */ null, /* secondCompetitor */ null));
        assertEquals(/* expected */ -1, lastRace(scheme, second, first, /* firstCompetitor */ null, /* secondCompetitor */ null));
        final List<Pair<RaceColumn, Double>> shorter = Collections.singletonList(new Pair<>(column, /* b */ 1.0));
        assertEquals(/* expected */ -1, lastRace(scheme, first, shorter, /* firstCompetitor */ null, /* secondCompetitor */ null));
    }

    @Test
    void extremeSeriesCountsWinsBeforeComparingTheLastRegatta() {
        final ScoringScheme scheme = new HighPointExtremeSailingSeriesOverall();
        final RaceColumn column = column();
        final List<Pair<RaceColumn, Double>> first = Arrays.asList(new Pair<>(column, /* b */ 10.0), new Pair<>(column, /* b */ 3.0));
        final List<Pair<RaceColumn, Double>> noWin = Arrays.asList(new Pair<>(column, /* b */ 9.0), new Pair<>(column, /* b */ 8.0));
        final List<Pair<RaceColumn, Double>> laterWin = Arrays.asList(new Pair<>(column, /* b */ 3.0), new Pair<>(column, /* b */ 10.0));
        assertEquals(/* expected */ -1, betterScore(scheme, first, noWin));
        assertEquals(/* expected */ 1, betterScore(scheme, first, laterWin));
        assertEquals(/* expected */ -1, betterScore(scheme, laterWin, first));
        assertEquals(/* expected */ 0, betterScore(scheme, Collections.emptyList(), Collections.emptyList()));
        assertEquals(/* expected */ 0, betterScore(scheme, noWin, Collections.emptyList()));
    }

    @Test
    void winTiesUseEachCompetitorsLastRaceForTheTrackedFinishFallback() {
        final ScoringScheme scheme = new HighPointByWinsTiesLastlyBrokenByOtherLeaderboard();
        final Competitor firstCompetitor = mock(Competitor.class);
        final Competitor secondCompetitor = mock(Competitor.class);
        final RaceColumn firstColumn = column();
        final RaceColumn secondColumn = column();
        final TrackedRace firstRace = mock(TrackedRace.class);
        final TrackedRace secondRace = mock(TrackedRace.class);
        when(firstColumn.getTrackedRace(firstCompetitor)).thenReturn(firstRace);
        when(secondColumn.getTrackedRace(secondCompetitor)).thenReturn(secondRace);
        when(firstRace.getRank(firstCompetitor, /* timePoint */ null, /* cache */ null)).thenReturn(/* rank */ 2);
        when(secondRace.getRank(secondCompetitor, /* timePoint */ null, /* cache */ null)).thenReturn(/* rank */ 3);
        final List<Pair<RaceColumn, Double>> first = Arrays.asList(new Pair<>(column(), /* b */ 1.0), new Pair<>(firstColumn, /* b */ 0.0));
        final List<Pair<RaceColumn, Double>> second = Collections.singletonList(new Pair<>(secondColumn, /* b */ 0.0));
        assertEquals(/* expected */ -1, lastRace(scheme, first, second, firstCompetitor, secondCompetitor));
        assertEquals(/* expected */ 1, lastRace(scheme, second, first, secondCompetitor, firstCompetitor));
        assertEquals(/* expected */ 0, lastRace(scheme, first, Collections.emptyList(), firstCompetitor, secondCompetitor));
    }

    @Test
    void promotionScoreSumSkipsUnscoredLaterStages() {
        final ScoringScheme scheme = new LowPointWithEliminatingMedalSeriesPromotingOneToFinalAndTwoToSemifinal();
        final Series scoredSeries = mock(Series.class);
        final Series laterSeries = mock(Series.class);
        when(scoredSeries.isMedal()).thenReturn(true);
        when(laterSeries.isMedal()).thenReturn(true);
        final RaceColumnInSeries scored = mock(RaceColumnInSeries.class);
        final RaceColumnInSeries later = mock(RaceColumnInSeries.class);
        when(scored.getSeries()).thenReturn(scoredSeries);
        when(later.getSeries()).thenReturn(laterSeries);
        final Iterable<Pair<RaceColumn, Double>> first = Arrays.asList(new Pair<>(scored, /* b */ 2.0), new Pair<>(later, /* b */ null));
        final Iterable<Pair<RaceColumn, Double>> second = Collections.singletonList(new Pair<>(scored, /* b */ 3.0));
        assertTrue(scheme.compareByScoreSum(/* o1 */ null, first::iterator, /* o1ScoreSum */ 2.0,
                /* o2 */ null, second::iterator, /* o2ScoreSum */ 3.0, /* nullScoresAreBetter */ false,
                /* haveValidMedalRaceScores */ true, () -> {
                    throw new AssertionError("Both competitors scored in the same stage; Opening ranks are unnecessary");
                }) < 0);
    }

    @Test
    void medalTotalsAreResolvedOnceBeforeTheBestScoreCallback() {
        final AtomicInteger totalReads = new AtomicInteger();
        final AtomicInteger bestScoreCalls = new AtomicInteger();
        final ScoringScheme scheme = mock(ScoringScheme.class, (final InvocationOnMock invocation) -> {
            final Object result;
            switch (invocation.getMethod().getName()) {
            case "getScoreComparator":
                result = new LowPoint().getScoreComparator(invocation.getArgument(/* index */ 0));
                break;
            case "compareByBetterScore":
                bestScoreCalls.incrementAndGet();
                assertEquals(/* expected */ 4, totalReads.get());
                final Iterable<Pair<RaceColumn, Double>> first = invocation.getArgument(/* index */ 1);
                final Iterable<Pair<RaceColumn, Double>> second = invocation.getArgument(/* index */ 3);
                for (int traversal = 0; traversal < 2; traversal++) {
                    assertEquals(Arrays.asList(/* a */ 1.0, /* a */ 2.0), Util.asList(Util.map(first, Pair::getB)));
                    assertEquals(Arrays.asList(/* a */ 3.0, /* a */ 4.0), Util.asList(Util.map(second, Pair::getB)));
                }
                assertEquals(/* expected */ 4, totalReads.get());
                result = -1;
                break;
            default:
                result = invocation.callRealMethod();
                break;
            }
            return result;
        });
        final Iterable<Pair<RaceColumn, Double>> scores = Arrays.asList(new Pair<>(column(), /* b */ 4.0), new Pair<>(column(), /* b */ 4.0));
        assertEquals(/* expected */ -1, scheme.compareByMedalRaceScore(/* o1 */ null, /* o2 */ null,
                /* o1MedalRaceScore */ 8.0, /* o2MedalRaceScore */ 8.0, scores::iterator, scores::iterator,
                /* timePoint */ null, /* leaderboard */ null, Collections.emptyMap(),
                (final Competitor competitor, final RaceColumn column) -> (double) totalReads.incrementAndGet(), /* nullScoresAreBetter */ false, /* cache */ null));
        assertEquals(/* expected */ 1, bestScoreCalls.get());
    }

    private RaceColumn column() {
        final RaceColumn result = mock(RaceColumn.class);
        when(result.getExplicitFactor()).thenReturn(/* factor */ 1.0);
        return result;
    }

    private int betterScore(final ScoringScheme scheme, final List<Pair<RaceColumn, Double>> first,
            final List<Pair<RaceColumn, Double>> second) {
        return Integer.signum(scheme.compareByBetterScore(/* o1 */ null, first::iterator, /* o2 */ null, second::iterator,
                Collections.emptyList(), /* nullScoresAreBetter */ false, /* timePoint */ null, /* leaderboard */ null,
                Collections.emptyMap(), /* totalPointsSupplier */ null, /* cache */ null));
    }

    private int lastRace(final ScoringScheme scheme, final List<Pair<RaceColumn, Double>> first,
            final List<Pair<RaceColumn, Double>> second, final Competitor firstCompetitor, final Competitor secondCompetitor) {
        return Integer.signum(scheme.compareByLastRace(first::iterator, second::iterator, /* nullScoresAreBetter */ false,
                firstCompetitor, secondCompetitor, /* timePoint */ null, /* cache */ null));
    }
}
