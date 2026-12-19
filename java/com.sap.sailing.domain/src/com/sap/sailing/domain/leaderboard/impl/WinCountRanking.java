package com.sap.sailing.domain.leaderboard.impl;

import java.util.function.BiFunction;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.leaderboard.Leaderboard;
import com.sap.sailing.domain.leaderboard.ScoringScheme;
import com.sap.sailing.domain.tracking.WindLegTypeAndLegBearingAndORCPerformanceCurveCache;
import com.sap.sse.common.TimePoint;

/**
 * Win arithmetic shared by win-based elimination stages. The caller supplies the exact stage columns and
 * effective scores; the scheme's {@link ScoringScheme#getWinCount} retains responsibility for recognizing a
 * winner and interpreting a manually entered carry. This operation neither awards carry wins nor selects
 * discards. In particular, a stage-local sum must not include wins earned in another Semifinal heat.
 * <p>
 * The historical first-to-two format compares counts only after either competitor reaches its target,
 * whereas Kite compares all counts, including provisional counts below the target. These are distinct
 * policies using the same arithmetic, not a change to the historical first-to-two sporting rule.
 */
public class WinCountRanking {
    private WinCountRanking() {
    }

    /** Sums the supplied columns once, including any explicit carry exactly as interpreted by the scheme. */
    public static int count(final ScoringScheme scheme, final Iterable<? extends RaceColumn> columns,
            final Leaderboard leaderboard, final Competitor competitor,
            final BiFunction<Competitor, RaceColumn, Double> points, final TimePoint timePoint,
            final WindLegTypeAndLegBearingAndORCPerformanceCurveCache cache) {
        int result = 0;
        for (final RaceColumn column : columns) {
            result += scheme.getWinCount(leaderboard, competitor, column, points.apply(competitor, column), timePoint,
                    c -> points.apply(c, column), cache);
        }
        return result;
    }

    /** Larger counts rank better; a target of zero also compares provisional counts below any winning target. */
    public static int compare(final int firstWins, final int secondWins, final int minimumWinsToCompare) {
        return firstWins >= minimumWinsToCompare || secondWins >= minimumWinsToCompare
                ? Integer.compare(secondWins, firstWins) : 0;
    }
}
