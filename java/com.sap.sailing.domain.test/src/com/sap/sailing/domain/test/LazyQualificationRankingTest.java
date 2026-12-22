package com.sap.sailing.domain.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.CompetitorWithBoat;
import com.sap.sailing.domain.base.Fleet;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.leaderboard.impl.FlexibleLeaderboardImpl;
import com.sap.sailing.domain.leaderboard.impl.LeaderboardTotalRankComparator;
import com.sap.sailing.domain.leaderboard.impl.LowPoint2026OlympicKiteAndIQFoil;
import com.sap.sailing.domain.leaderboard.impl.RankAndRankComparable;
import com.sap.sailing.domain.leaderboard.impl.ThresholdBasedResultDiscardingRuleImpl;
import com.sap.sailing.domain.test.mock.MockedTrackedRaceWithStartTimeAndRanks;
import com.sap.sailing.domain.tracking.WindLegTypeAndLegBearingAndORCPerformanceCurveCache;
import com.sap.sse.common.TimePoint;
import com.sap.sse.common.Util;
import com.sap.sse.common.impl.MillisecondsTimePoint;

/**
 * Guards the demand boundary of the actual Olympic calculation with a large Qualification and four
 * finalists. Every comparison calculation reads carried points for its two sailors. Counting those
 * calls distinguishes the requested Final comparison from any nested Qualification sorting, without
 * depending on elapsed time or replacing the scoring scheme with a mock. Tracking ranks are cached,
 * as in production, so the fixture itself does not rebuild the population for every score lookup.
 */
class LazyQualificationRankingTest {
    private static final TimePoint START = new MillisecondsTimePoint(/* millis */ 1000);
    private static final TimePoint AFTER = new MillisecondsTimePoint(/* millis */ 2000);

    private static class CountingLeaderboard extends FlexibleLeaderboardImpl {
        private static final long serialVersionUID = -8966614212493122612L;
        private int carriedPointReads;

        private CountingLeaderboard() {
            super("Lazy Qualification", new ThresholdBasedResultDiscardingRuleImpl(new int[] { 5, 10 }),
                    new LowPoint2026OlympicKiteAndIQFoil(), /* courseArea */ null);
        }

        @Override
        public double getCarriedPoints(final Competitor competitor) {
            carriedPointReads++;
            return super.getCarriedPoints(competitor);
        }
    }

    private static class CachedRace extends MockedTrackedRaceWithStartTimeAndRanks {
        private static final long serialVersionUID = -7578076276741841947L;
        private final LinkedHashMap<Competitor, RankAndRankComparable> ranks;

        private CachedRace(final List<Competitor> sailors) {
            super(START, sailors);
            ranks = super.getCompetitorsFromBestToWorstAndRankAndRankComparable(AFTER, /* cache */ null);
        }

        @Override
        public LinkedHashMap<Competitor, RankAndRankComparable> getCompetitorsFromBestToWorstAndRankAndRankComparable(
                final TimePoint timePoint, final WindLegTypeAndLegBearingAndORCPerformanceCurveCache cache) {
            return ranks;
        }
    }

    private static class Fixture {
        private final CountingLeaderboard leaderboard = new CountingLeaderboard();
        private final List<Competitor> sailors;
        private final RaceColumn finalRace;

        private Fixture(final int size) {
            sailors = LeaderboardScoringAndRankingTestBase.createCompetitors(size);
            for (int race = 0; race < 10; race++) {
                leaderboard.addRace(new CachedRace(sailors), "Q" + race, /* medalRace */ false);
            }
            leaderboard.addRace(new CachedRace(sailors.subList(/* fromIndex */ 5, /* toIndex */ 10)), "QF", /* medalRace */ true);
            leaderboard.addRace(new CachedRace(sailors.subList(/* fromIndex */ 2, /* toIndex */ 7)), "SF", /* medalRace */ true);
            final RaceColumn carry = leaderboard.addRaceColumn("Carry", /* medalRace */ true);
            final List<Competitor> finalists = sailors.subList(/* fromIndex */ 0, /* toIndex */ 4);
            for (final Competitor competitor : finalists) {
                leaderboard.getScoreCorrection().correctScore(competitor, carry, /* correctedScore */ 0.0);
            }
            finalRace = leaderboard.addRace(new CachedRace(finalists), "F1", /* medalRace */ true);
        }

        private LeaderboardTotalRankComparator calculation() {
            return new LeaderboardTotalRankComparator(leaderboard, AFTER, leaderboard.getScoringScheme(),
                    /* nullScoresAreBetter */ false, leaderboard.getRaceColumns(), /* cache */ null);
        }

        private void assertDecisiveWithoutQualification(final LeaderboardTotalRankComparator ranking,
                final int first, final int second) {
            leaderboard.carriedPointReads = 0;
            assertTrue(ranking.compare(sailors.get(first), sailors.get(second)) < 0);
            assertEquals(/* expected */ 2, leaderboard.carriedPointReads,
                    "Only the requested pair may be compared; no Qualification sort");
        }
    }

    @TestFactory
    Stream<DynamicTest> repeatedFinalUpdatesDoNotSortLargeQualificationUnlessNeeded() {
        return Stream.of(/* values */ 200, 800).map(size -> DynamicTest.dynamicTest(size + " qualifiers, four finalists", () -> {
            final Fixture fixture = new Fixture(size);
            for (int update = 0; update < 3; update++) {
                final LeaderboardTotalRankComparator ranking = fixture.calculation();
                fixture.assertDecisiveWithoutQualification(ranking, /* first */ 0, /* second */ 1);
                fixture.assertDecisiveWithoutQualification(ranking, /* first */ 1, /* second */ 2);
                fixture.assertDecisiveWithoutQualification(ranking, /* first */ 2, /* second */ 3);
                fixture.leaderboard.getScoreCorrection().correctScore(fixture.sailors.get(/* index */ 3), fixture.finalRace, 4.0 + update);
            }
        }));
    }

    @Test
    void unrelatedFinalAndEarlierStageTiesDoNotRequestQualification() {
        final Fixture fixture = new Fixture(/* size */ 200);
        fixture.leaderboard.getScoreCorrection().correctScore(fixture.sailors.get(/* index */ 2), fixture.finalRace, /* correctedScore */ 4.0);
        final RaceColumn semifinal = fixture.leaderboard.getRaceColumnByName("SF");
        fixture.leaderboard.getScoreCorrection().correctScore(fixture.sailors.get(/* index */ 4), semifinal, /* correctedScore */ 4.0);
        fixture.assertDecisiveWithoutQualification(fixture.calculation(), /* first */ 0, /* second */ 1);
    }

    @Test
    void activeFinalAssignmentsSufficeEvenWhenIndividualScoresAreMissing() throws Exception {
        final Fixture fixture = new Fixture(/* size */ 200);
        final Fleet fleet = Util.first(fixture.finalRace.getFleets());
        fixture.finalRace.enableCompetitorRegistrationOnRaceLog(fleet);
        for (final Competitor finalist : fixture.sailors.subList(/* fromIndex */ 0, /* toIndex */ 4)) {
            fixture.finalRace.registerCompetitor((CompetitorWithBoat) finalist, fleet);
        }
        fixture.finalRace.setTrackedRace(fleet, /* race */ null);
        fixture.leaderboard.getScoreCorrection().correctScore(fixture.sailors.get(/* index */ 0), fixture.finalRace, /* correctedScore */ 1.0);
        fixture.assertDecisiveWithoutQualification(fixture.calculation(), /* first */ 0, /* second */ 1);
    }

    @Test
    void tiedFinalRequestsQualificationOnceAndNewCalculationsSeeCorrections() {
        final Fixture fixture = new Fixture(/* size */ 200);
        fixture.leaderboard.getScoreCorrection().correctScore(fixture.sailors.get(/* index */ 2), fixture.finalRace, /* correctedScore */ 4.0);
        final LeaderboardTotalRankComparator ranking = fixture.calculation();
        fixture.assertDecisiveWithoutQualification(ranking, /* first */ 0, /* second */ 1);
        fixture.leaderboard.carriedPointReads = 0;
        assertTrue(ranking.compare(fixture.sailors.get(/* index */ 2), fixture.sailors.get(/* index */ 3)) < 0);
        assertTrue(fixture.leaderboard.carriedPointReads > 2, "The tied pair really needs Qualification");
        fixture.assertDecisiveWithoutQualification(ranking, /* first */ 2, /* second */ 3);
        for (int race = 0; race < 10; race++) {
            fixture.leaderboard.getScoreCorrection().correctScore(fixture.sailors.get(/* index */ 3),
                    fixture.leaderboard.getRaceColumnByName("Q" + race), /* correctedScore */ 0.5);
        }
        final LeaderboardTotalRankComparator corrected = fixture.calculation();
        fixture.assertDecisiveWithoutQualification(corrected, /* first */ 0, /* second */ 1);
        fixture.leaderboard.carriedPointReads = 0;
        assertTrue(corrected.compare(fixture.sailors.get(/* index */ 3), fixture.sailors.get(/* index */ 2)) < 0);
        assertTrue(fixture.leaderboard.carriedPointReads > 2, "A new calculation must not reuse the old Qualification result");
        fixture.assertDecisiveWithoutQualification(ranking, /* first */ 2, /* second */ 3);
    }

    @Test
    void fullFieldStillRanksQualificationOnlyCompetitors() {
        final Fixture fixture = new Fixture(/* size */ 200);
        final List<Competitor> ranked = Util.asList(fixture.leaderboard.getCompetitorsFromBestToWorst(AFTER));
        assertEquals(fixture.sailors, ranked);
    }
}
