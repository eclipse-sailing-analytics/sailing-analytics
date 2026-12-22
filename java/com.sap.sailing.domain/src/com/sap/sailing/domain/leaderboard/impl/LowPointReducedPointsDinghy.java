package com.sap.sailing.domain.leaderboard.impl;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.base.RaceColumnInSeries;
import com.sap.sailing.domain.base.Series;
import com.sap.sailing.domain.common.ScoringSchemeType;
import com.sap.sailing.domain.leaderboard.Leaderboard;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingPolicy;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingPolicyContext;
import com.sap.sailing.domain.leaderboard.RankingResultDefinition;
import com.sap.sailing.domain.leaderboard.ResultDiscardingRule;
import com.sap.sailing.domain.leaderboard.ThresholdBasedResultDiscardingRule;
import com.sap.sailing.domain.leaderboard.impl.IndependentRankingResult.QualificationTiePolicy;
import com.sap.sailing.domain.leaderboard.impl.ReducedPointsFinalsRankingRule.TiePolicy;
import com.sap.sse.common.TimePoint;
import com.sap.sse.common.Util;

/**
 * Three low-point presets for dinghy events carrying reduced Qualification points into two
 * Finals races. Select the variant specified by the event's instructions: full A8 directly,
 * Finals subtotal before full A8, or Finals A8.2 alone. All three first compare carry plus sailed
 * Finals points and finally fall back to an independent full-A8 Qualification result. In
 * particular, {@code FINALS_A82_ONLY} changes Finals, not Qualification. Events prescribing a
 * different Qualification policy require their own explicit composition rather than inferring
 * that policy from boat class, column names or fleet counts.
 * <p>
 * Configure one resetting Medal Series with factor one and no discards. Its first column is
 * the manually entered reduced-points carry, followed by up to two sailed Finals columns. This
 * positional binding is independent of localized names and the optional carry flag, and is
 * taken from the complete leaderboard even for selected-prefix calculations. A flexible
 * leaderboard uses its first Medal column equivalently; this class supplies its Final-only
 * total because flexible columns cannot express a score reset. Original Qualification scores,
 * their factors and their configured discard pools remain authoritative for Qualification.
 * <p>
 * No score compression, minimum-race decision, automatic promotion or inferred abandonment is
 * performed here. Register the actual finalists and supply their carry and race results. See
 * {@link ReducedPointsFinalsRankingRule} for partial-score activation and tie scope. Ordinary
 * cell values and points totals are retained; these Finals are not win-count races. Contradictory
 * Finals settings are rejected rather than silently replacing the stored event configuration.
 */
public class LowPointReducedPointsDinghy extends LowPoint {
    private static final long serialVersionUID = -3567859404597860406L;
    private final ScoringSchemeType type;
    private final TiePolicy tiePolicy;

    public LowPointReducedPointsDinghy(final ScoringSchemeType type) {
        this.type = type;
        switch (type) {
        case LOW_POINT_REDUCED_POINTS_DINGHY_FINALS_A8:
            tiePolicy = TiePolicy.A8;
            break;
        case LOW_POINT_REDUCED_POINTS_DINGHY_FINALS_SUM_THEN_A8:
            tiePolicy = TiePolicy.SUM_THEN_A8;
            break;
        case LOW_POINT_REDUCED_POINTS_DINGHY_FINALS_A82_ONLY:
            tiePolicy = TiePolicy.A82_ONLY;
            break;
        default:
            throw new IllegalArgumentException("Not a reduced-points dinghy preset: " + type);
        }
    }

    @Override
    public ScoringSchemeType getType() {
        return type;
    }

    @Override
    public Optional<LeaderboardRankingPolicy> getLeaderboardRankingPolicy(final LeaderboardRankingPolicyContext context) {
        final Optional<LeaderboardRankingPolicy> result;
        if (getClass() == LowPointReducedPointsDinghy.class) {
            result = Optional.of(createLeaderboardRankingPolicy(context, QualificationTiePolicy.A8.getLeaderboardRankingPolicy()));
        } else {
            result = Optional.empty();
        }
        return result;
    }

    /**
     * Builds the common Finals composition with the independently selected Qualification policy.
     * This is an explicit runtime extension point for formats owning their source policy, not a
     * persisted override of this preset's identity. The three factory presets always select full
     * A8. A future configured format, or a separate preset identity, can select A8.2-only here
     * without copying the Finals implementation. Subclasses must explicitly opt in through
     * {@link #getLeaderboardRankingPolicy(LeaderboardRankingPolicyContext)} and preserve their own persistence semantics.
     * The supplied Qualification policy must exclude terminal display-name ordering.
     */
    public LeaderboardRankingPolicy createLeaderboardRankingPolicy(final LeaderboardRankingPolicyContext context, final LeaderboardRankingPolicy qualificationPolicy) {
        final RaceColumn carry = carryColumn(context.getLeaderboard());
        validateFinals(context.getLeaderboard(), carry);
        final List<RaceColumn> qualification = new ArrayList<>();
        final List<RaceColumn> finals = new ArrayList<>();
        for (final RaceColumn column : context.getRaceColumns()) {
            (column.isMedalRace() ? finals : qualification).add(column);
        }
        final RankingResultDefinition<IndependentRankingResult> opening = new RankingResultDefinition<>(
                calculation -> IndependentRankingResult.qualification(calculation, qualification, qualificationPolicy));
        return new LeaderboardRankingPolicy(Arrays.asList(DefaultLeaderboardRankingRules.AUTHORITATIVE_FLEETS,
                DefaultLeaderboardRankingRules.PROVISIONAL_FLEETS,
                new ReducedPointsFinalsRankingRule(finals, carry, tiePolicy, opening),
                DefaultLeaderboardRankingRules.STABLE_DISPLAY_ORDER));
    }

    private RaceColumn carryColumn(final Leaderboard leaderboard) {
        return Util.first(Util.filter(leaderboard.getRaceColumns(), RaceColumn::isMedalRace));
    }

    private void validateFinals(final Leaderboard leaderboard, final RaceColumn carry) {
        int columns = 0;
        for (final RaceColumn column : leaderboard.getRaceColumns()) {
            if (column.isMedalRace()) {
                columns++;
                final ResultDiscardingRule discards;
                if (column instanceof RaceColumnInSeries) {
                    final Series series = ((RaceColumnInSeries) column).getSeries();
                    if (!series.isStartsWithZeroScore() || series != ((RaceColumnInSeries) carry).getSeries()) {
                        throw new IllegalArgumentException("Reduced-points dinghy scoring requires one resetting Medal Series");
                    }
                    if (series.getResultDiscardingRule() != null) {
                        discards = series.getResultDiscardingRule();
                    } else {
                        discards = leaderboard.getResultDiscardingRule();
                    }
                } else {
                    discards = leaderboard.getResultDiscardingRule();
                }
                final boolean noDiscards = discards instanceof PerSeriesResultDiscardingRuleImpl
                        || discards instanceof ThresholdBasedResultDiscardingRule
                                && ((ThresholdBasedResultDiscardingRule) discards).getDiscardIndexResultsStartingWithHowManyRaces().length == 0;
                if (getScoreFactor(column) != 1.0 || !noDiscards || column != carry && column.isCarryForward()) {
                    throw new IllegalArgumentException("Dinghy Finals require factor 1, no discards and only the initial carry");
                }
            }
        }
        if (columns > 3) {
            throw new IllegalArgumentException("Dinghy Finals allow one carry and at most two races");
        }
    }

    @Override
    public double getScoreFactor(final RaceColumn column) {
        final Double explicit = column.getExplicitFactor();
        return explicit == null ? 1.0 : explicit;
    }

    /** Uses the same carry-inclusive Final points as ranking, including on flexible leaderboards. */
    @Override
    public double getNetPoints(final AbstractSimpleLeaderboardImpl leaderboard, final Competitor competitor,
            final Iterable<RaceColumn> raceColumnsToConsider, final TimePoint timePoint) {
        final List<RaceColumn> columns = Util.asList(raceColumnsToConsider);
        final Set<RaceColumn> discards = leaderboard.getResultDiscardingRule().getDiscardedRaceColumns(competitor,
                leaderboard, columns, timePoint, this);
        boolean hasFinalScore = false;
        double finalPoints = 0;
        for (final RaceColumn column : columns) {
            if (column.isMedalRace() && isValidInNetScore(leaderboard, column, competitor, timePoint)) {
                final Double net = getNetPointsForScoreSum(leaderboard, competitor, column, timePoint, discards);
                if (net != null) {
                    hasFinalScore = true;
                    finalPoints += net;
                }
            }
        }
        final double result;
        if (hasFinalScore) {
            result = finalPoints;
        } else {
            result = super.getNetPoints(leaderboard, competitor, columns, timePoint);
        }
        return result;
    }
}
