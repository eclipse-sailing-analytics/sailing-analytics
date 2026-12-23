package com.sap.sailing.domain.leaderboard;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

import com.sap.sailing.domain.leaderboard.impl.DefaultLeaderboardRankingRules;
import com.sap.sailing.domain.ranking.RankingMetric;

/**
 * Orders competitors' leaderboard results by an immutable sequence of {@link LeaderboardRankingRule rules} supplied by
 * a {@link ScoringScheme}. The calculation may cover the entire leaderboard or selected race columns, for example an
 * independently ranked Qualification stage used to break a Finals tie. This is distinct from {@link RankingMetric},
 * which compares performance within one race or leg. The policy uses prepared scores, fleet assignments and dependent
 * stage results to decide leaderboard order; it does not replace the metric used to determine race places.
 * <p>
 * There is no catalogue of permitted compositions or rule implementation classes: independent bundles can supply their
 * own {@link LeaderboardRankingRule} instances alongside standard rules. The sequence is defensively copied; rules
 * themselves must satisfy their interface's concurrent-reuse contract.
 * <p>
 * Execution stops at the first non-zero comparison. An empty or reordered fleet preamble is not supported by the
 * existing preparer: a decisive fleet result can accompany incomplete score data. Consequently the sequence must start
 * with the standard {@link DefaultLeaderboardRankingRules#AUTHORITATIVE_FLEETS} instance. The remaining rules are
 * unrestricted implementations. If the standard display fallback is included, it must be the last rule; otherwise it
 * could hide a later sporting decision. Omitting that fallback permits an undecided result when all supplied rules
 * return zero.
 * <p>
 * This class is final so that its validated sequence cannot be overridden with an unvalidated or changing sequence.
 * Extensibility is through the rules and their parameters, not through overriding policy storage. Policies are runtime
 * execution plans, not serializable event configuration.
 */
public final class LeaderboardRankingPolicy {
    private final List<LeaderboardRankingRule> rules;

    /**
     * Copies and validates the entire sequence. A result-specific override supplies a replacement
     * sequence, rather than merging independent switches into an accidental ordering.
     *
     * @param rules sequence beginning with the standard authoritative-fleet rule; no null entries
     * @throws IllegalArgumentException if the fleet preamble is absent or the standard display rule is not terminal
     * @throws NullPointerException if the sequence or an entry is null
     */
    public LeaderboardRankingPolicy(final Iterable<? extends LeaderboardRankingRule> rules) {
        final List<LeaderboardRankingRule> copy = new ArrayList<>();
        for (final LeaderboardRankingRule rule : rules) {
            copy.add(Objects.requireNonNull(rule, "ranking rule"));
        }
        if (copy.isEmpty() || copy.get(/* index */ 0) != DefaultLeaderboardRankingRules.AUTHORITATIVE_FLEETS) {
            throw new IllegalArgumentException("Ranking must begin with the authoritative-fleet rule");
        }
        for (int index = 0; index < copy.size() - 1; index++) {
            if (copy.get(index) == DefaultLeaderboardRankingRules.STABLE_DISPLAY_ORDER) {
                throw new IllegalArgumentException("The display fallback must be the last ranking rule");
            }
        }
        this.rules = Collections.unmodifiableList(copy);
    }

    /** Returns the unmodifiable execution sequence. Rule order is part of the sporting definition. */
    public List<LeaderboardRankingRule> getRules() {
        return rules;
    }
}
