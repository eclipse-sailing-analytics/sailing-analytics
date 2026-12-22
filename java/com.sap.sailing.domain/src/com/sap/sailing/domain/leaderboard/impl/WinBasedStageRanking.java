package com.sap.sailing.domain.leaderboard.impl;

import java.util.Comparator;
import java.util.function.BiFunction;
import java.util.function.ToIntFunction;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.leaderboard.Leaderboard;
import com.sap.sailing.domain.leaderboard.ScoringScheme;
import com.sap.sailing.domain.tracking.WindLegTypeAndLegBearingAndORCPerformanceCurveCache;
import com.sap.sse.common.TimePoint;

/**
 * Sporting order inside one win-based stage or one Semifinal heat: wins, reverse race evidence, then
 * an independently supplied fallback. Cross-heat interleaving is deliberately a separate operation:
 * a sailor's three wins in heat A cannot be compared directly with two wins in heat B.
 * <p>
 * The win columns and reverse-comparison columns are separate scopes. Historical Kite includes its
 * carry column in the latter; the 2026 Final excludes the carry and compares effective race ranks.
 * The fallback can consequently be the historical Opening comparator or a display-free Qualification
 * sporting result. No stage result, discard choice, or competitor cache is stored by this helper.
 */
public class WinBasedStageRanking {
    private WinBasedStageRanking() {
    }

    /** Compares one heat, retaining the caller's declared chronology and score/rank interpretation. */
    public static <T> int compare(final Competitor first, final Competitor second,
            final Iterable<? extends RaceColumn> winColumns, final Iterable<? extends RaceColumn> tieColumns,
            final ScoringScheme scheme, final Leaderboard leaderboard,
            final BiFunction<Competitor, RaceColumn, Double> points,
            final BiFunction<Competitor, RaceColumn, T> raceEvidence, final Comparator<T> raceComparator,
            final Comparator<Competitor> fallback, final TimePoint timePoint,
            final WindLegTypeAndLegBearingAndORCPerformanceCurveCache cache) {
        return compare(first, second, competitor -> WinCountRanking.count(scheme, winColumns, leaderboard,
                competitor, points, timePoint, cache), tieColumns, raceEvidence, raceComparator, fallback);
    }

    /** Reuses prepared stage totals while retaining the same reverse-race and fallback decisions. */
    public static <T> int compare(final Competitor first, final Competitor second, final ToIntFunction<Competitor> wins,
            final Iterable<? extends RaceColumn> tieColumns, final BiFunction<Competitor, RaceColumn, T> raceEvidence,
            final Comparator<T> raceComparator, final Comparator<Competitor> fallback) {
        final int winsComparison = WinCountRanking.compare(wins.applyAsInt(first), wins.applyAsInt(second),
                /* minimumWinsToCompare */ 0);
        final int raceComparison;
        if (winsComparison == 0) {
            raceComparison = ReverseRaceColumnComparison.compare(tieColumns, first, second, raceEvidence, raceComparator);
        } else {
            raceComparison = winsComparison;
        }
        final int result;
        if (raceComparison == 0) {
            result = fallback.compare(first, second);
        } else {
            result = raceComparison;
        }
        return result;
    }
}
