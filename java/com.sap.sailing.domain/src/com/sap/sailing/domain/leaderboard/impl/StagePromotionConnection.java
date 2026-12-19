package com.sap.sailing.domain.leaderboard.impl;

import com.sap.sailing.domain.base.Competitor;

/**
 * A sporting advancement connection between two explicitly ordered elimination stages. For example,
 * Quarterfinal ranks 1–2 advance to Semifinal. Connections affect ranking entitlements when the
 * destination has results; they never modify race assignments. Multiple source heats may feed one
 * destination by supplying multiple connections. The complete source result resolves source ties;
 * a tie straddling the cutoff does not invent an advancement by display name.
 */
public class StagePromotionConnection {
    private final int sourceStage;
    private final int destinationStage;
    private final int firstRank;
    private final int lastRank;

    public StagePromotionConnection(final int sourceStage, final int destinationStage, final int firstRank, final int lastRank) {
        if (sourceStage < 0 || destinationStage <= sourceStage || firstRank < 1 || lastRank < firstRank) {
            throw new IllegalArgumentException("Promotion must connect earlier to later stages with a valid rank range");
        }
        this.sourceStage = sourceStage;
        this.destinationStage = destinationStage;
        this.firstRank = firstRank;
        this.lastRank = lastRank;
    }

    public int getSourceStage() {
        return sourceStage;
    }

    public int getDestinationStage() {
        return destinationStage;
    }

    public boolean promotes(final Competitor competitor, final IndependentRankingResult source) {
        return source.contains(competitor) && source.getBestRank(competitor) >= firstRank
                && source.getWorstRank(competitor) <= lastRank;
    }
}
