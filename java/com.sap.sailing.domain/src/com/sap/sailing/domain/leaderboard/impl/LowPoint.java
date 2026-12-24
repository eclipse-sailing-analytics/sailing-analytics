package com.sap.sailing.domain.leaderboard.impl;

import java.util.Arrays;
import java.util.Optional;

import com.sap.sailing.domain.leaderboard.LeaderboardRankingPolicy;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingPolicyContext;

/**
 * The ordinary low-point preset selected for
 * {@link com.sap.sailing.domain.common.ScoringSchemeType#LOW_POINT}. Point assignment and legacy
 * callbacks come from {@link AbstractLowPoint}; this concrete preset additionally supplies the
 * ordinary composed ranking policy. Subclasses inherit that policy through normal dispatch.
 * Formats that need their legacy ranking callbacks instead should extend {@link AbstractLowPoint}.
 */
public class LowPoint extends AbstractLowPoint {
    private static final long serialVersionUID = -2767385186133743330L;
    private static final Optional<LeaderboardRankingPolicy> RANKING_POLICY = Optional.of(new LeaderboardRankingPolicy(Arrays.asList(
            DefaultLeaderboardRankingRules.AUTHORITATIVE_FLEETS,
            DefaultLeaderboardRankingRules.LATEST_MEDAL_STAGE,
            DefaultLeaderboardRankingRules.PROVISIONAL_FLEETS,
            DefaultLeaderboardRankingRules.PARTICIPATION,
            DefaultLeaderboardRankingRules.TOTAL_POINTS,
            DefaultLeaderboardRankingRules.MEDAL_POINTS,
            DefaultLeaderboardRankingRules.MEDAL_BEST_SCORES,
            DefaultLeaderboardRankingRules.OVERALL_BEST_SCORES,
            DefaultLeaderboardRankingRules.LAST_RACE,
            DefaultLeaderboardRankingRules.STABLE_DISPLAY_ORDER)));

    /**
     * Supplies this preset's complete ordinary sequence, in exactly this order:
     * <ol>
     * <li>{@link DefaultLeaderboardRankingRules#AUTHORITATIVE_FLEETS}</li>
     * <li>{@link DefaultLeaderboardRankingRules#LATEST_MEDAL_STAGE}</li>
     * <li>{@link DefaultLeaderboardRankingRules#PROVISIONAL_FLEETS}</li>
     * <li>{@link DefaultLeaderboardRankingRules#PARTICIPATION}</li>
     * <li>{@link DefaultLeaderboardRankingRules#TOTAL_POINTS}</li>
     * <li>{@link DefaultLeaderboardRankingRules#MEDAL_POINTS}</li>
     * <li>{@link DefaultLeaderboardRankingRules#MEDAL_BEST_SCORES}</li>
     * <li>{@link DefaultLeaderboardRankingRules#OVERALL_BEST_SCORES}</li>
     * <li>{@link DefaultLeaderboardRankingRules#LAST_RACE}</li>
     * <li>{@link DefaultLeaderboardRankingRules#STABLE_DISPLAY_ORDER}</li>
     * </ol>
     * Medal best scores precede overall best scores. Both scopes retain the already selected
     * discard decisions, and the sequence preserves the historical ordinary-preset behavior.
     * The shared policy contains stateless reusable rule instances.
     */
    @Override
    public Optional<LeaderboardRankingPolicy> getLeaderboardRankingPolicy(final LeaderboardRankingPolicyContext context) {
        return RANKING_POLICY;
    }
}
