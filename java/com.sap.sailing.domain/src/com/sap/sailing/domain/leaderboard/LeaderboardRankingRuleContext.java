package com.sap.sailing.domain.leaderboard;

import java.util.List;
import java.util.Map;
import java.util.Set;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.tracking.WindLegTypeAndLegBearingAndORCPerformanceCurveCache;
import com.sap.sse.common.TimePoint;

/**
 * Calculation-local services available to built-in and independently supplied {@link LeaderboardRankingRule rules}
 * while a {@link LeaderboardRankingPolicy} compares leaderboard results, including results for selected stages.
 * This API exposes values and read-only collection views, not mutable calculation maps. Referenced
 * leaderboards, competitors and columns remain domain objects: rules must not mutate them. The
 * tracking cache is an explicitly shared calculation service and may be used for its intended
 * memoization operations. Do not retain this context beyond its owning comparator's lifetime.
 * <p>
 * Total points, net points and discards were eagerly prepared for the captured leaderboard, time
 * and selected columns. Comparison-time leaderboard access deliberately remains virtual: a comparator
 * subclass can supply another leaderboard for live validity, carried points or membership. These
 * are different providers, and one must not be substituted for the other. Collection immutability
 * does not make the underlying domain an atomic snapshot.
 * <p>
 * Opening ranking stays lazy and uses the existing captured leaderboard, original population and
 * scheme callback. A rule must only request it if earlier decisions left a tie requiring that
 * result. Requesting dependent results must not recurse into the same unfinished result; callers
 * must also respect the domain's lock order and must not wait for work needing locks they hold.
 */
public interface LeaderboardRankingRuleContext {
    /**
     * Resolves a dependent result within this calculation. Standard composed calculations retain completed
     * evidence and reject recursive dependency cycles. Older external context implementations remain binary
     * compatible and can explicitly add this capability; the default reports its absence.
     */
    default <T> T getResult(final RankingResultDefinition<T> definition) {
        throw new UnsupportedOperationException("This ranking context does not resolve dependent results");
    }

    /** Returns the scheme supplied to the comparator, including its numerical and weighting adapters. */
    ScoringScheme getScoringScheme();

    /** Returns the comparator's missing-score preference, unchanged. */
    boolean isNullScoresAreBetter();

    /** Returns the scoring time used for preparation and scheme callbacks. */
    TimePoint getTimePoint();

    /** Invokes the comparator's virtual leaderboard accessor at comparison time. */
    Leaderboard getLeaderboard();

    /** Returns the captured leaderboard used for eager preparation and lazy Opening ranking. */
    Leaderboard getCapturedLeaderboard();

    /** Returns an unmodifiable copy of the selected columns in their supplied order. */
    List<RaceColumn> getRaceColumns();

    /**
     * Returns cached unweighted total points, or null for a missing value or an unprepared key.
     * This does not calculate new points or change their corrections and penalties.
     */
    Double getTotalPoints(final Competitor competitor, final RaceColumn column);

    /**
     * Recognizes this column's win or carry contribution from captured total points. The standard
     * calculation reuses completed bulk evidence when the scheme explicitly supports it; external
     * contexts and other schemes retain the original callback. This does not apply Series resets.
     */
    default int getWinCount(final Competitor competitor, final RaceColumn column) {
        return getScoringScheme().getWinCount(getCapturedLeaderboard(), competitor, column,
                getTotalPoints(competitor, column), getTimePoint(), other -> getTotalPoints(other, column), getTrackingCache());
    }

    /** Returns cached weighted/discarded net points, or null for a missing value or an unprepared key. */
    Double getNetPoints(final Competitor competitor, final RaceColumn column);

    /**
     * Returns an unmodifiable view of the authoritative discard set for a prepared competitor.
     * A narrower tie-breaking view must use this set rather than select a new discard budget.
     * The competitor must belong to the population for which this comparator prepared scores.
     */
    Set<RaceColumn> getDiscardedRaceColumns(final Competitor competitor);

    /**
     * Returns an unmodifiable view of the lazily evaluated Opening ranks. The existing scheme
     * defines the Opening scope and the captured leaderboard supplies its original population.
     * This is not automatically an independent Qualification result or a shared-rank calculation.
     */
    Map<Competitor, Integer> getOpeningSeriesRanks();

    /** Returns the caller's shared tracking calculation cache, possibly null. */
    WindLegTypeAndLegBearingAndORCPerformanceCurveCache getTrackingCache();

    /**
     * Applies the existing natural-string display fallback to the competitors' stable criteria.
     * A non-zero result orders their display; it does not independently resolve a sporting tie.
     */
    int compareByStableDisplayOrder(final Competitor o1, final Competitor o2);
}
