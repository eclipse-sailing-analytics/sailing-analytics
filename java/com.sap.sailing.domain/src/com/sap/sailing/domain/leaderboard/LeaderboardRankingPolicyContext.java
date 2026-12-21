package com.sap.sailing.domain.leaderboard;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sse.common.TimePoint;

/**
 * Inputs available when a {@link ScoringScheme} selects a {@link LeaderboardRankingPolicy} for a new leaderboard
 * calculation, including a calculation restricted to selected stages.
 * The captured leaderboard supplies the authoritative event settings. Its columns can refer to
 * Series, but a flexible leaderboard has no Series and needs no synthetic regatta to use this API.
 * A scheme can bind a rule's parameters to these settings and the requested column scope, or return
 * a shared policy when its sequence is independent of the event.
 * <p>
 * The selected-column sequence is copied and unmodifiable. Referenced domain objects remain live;
 * this context is not an atomic snapshot of event configuration. Do not mutate them or calculate
 * scores, Opening rankings or other dependent results while selecting a policy. The policy is
 * selected once per comparator and is never persisted as part of a scoring scheme. A new comparator
 * is required when a changed setting needs a different composition.
 * <p>
 * This leaderboard is the captured construction argument. Policy resolution does not invoke a
 * comparator subclass's virtual leaderboard accessor, which may not be usable during construction.
 * Runtime access and lazy results are provided separately by {@link LeaderboardRankingRuleContext}.
 */
public class LeaderboardRankingPolicyContext {
    private final Leaderboard leaderboard;
    private final List<RaceColumn> raceColumns;
    private final TimePoint timePoint;
    private final boolean nullScoresAreBetter;

    public LeaderboardRankingPolicyContext(final Leaderboard leaderboard, final Iterable<RaceColumn> raceColumns,
            final TimePoint timePoint, final boolean nullScoresAreBetter) {
        this.leaderboard = Objects.requireNonNull(leaderboard, "leaderboard");
        final List<RaceColumn> selectedColumns = new ArrayList<>();
        for (final RaceColumn column : raceColumns) {
            selectedColumns.add(Objects.requireNonNull(column, "race column"));
        }
        this.raceColumns = Collections.unmodifiableList(selectedColumns);
        this.timePoint = timePoint;
        this.nullScoresAreBetter = nullScoresAreBetter;
    }

    /** Returns the captured leaderboard; its existing settings remain authoritative. */
    public Leaderboard getLeaderboard() {
        return leaderboard;
    }

    /** Returns the requested columns in their supplied order, not necessarily the entire leaderboard. */
    public List<RaceColumn> getRaceColumns() {
        return raceColumns;
    }

    /** Returns the scoring time passed to the comparator, which may be null under the caller's contract. */
    public TimePoint getTimePoint() {
        return timePoint;
    }

    /** Returns the missing-score preference to pass to the supplied scheme's score comparator. */
    public boolean isNullScoresAreBetter() {
        return nullScoresAreBetter;
    }
}
