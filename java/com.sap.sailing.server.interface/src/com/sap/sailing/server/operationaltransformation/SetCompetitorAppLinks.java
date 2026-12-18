package com.sap.sailing.server.operationaltransformation;

import java.util.ArrayList;

import com.sap.sailing.domain.common.CompetitorAppLink;
import com.sap.sailing.domain.common.CompetitorAppLinksConfiguration;
import com.sap.sailing.server.interfaces.RacingEventService;
import com.sap.sailing.server.interfaces.RacingEventServiceOperation;
import com.sap.sse.common.Util;

/**
 * Replaces the server's own list of apps that are offered to competitors in addition to Sail Insight. See
 * {@link RacingEventService#setCompetitorAppLinks(Iterable)}.
 */
public class SetCompetitorAppLinks extends AbstractRacingEventServiceOperation<Void> {
    private static final long serialVersionUID = 1457187857937720484L;
    private final ArrayList<CompetitorAppLink> competitorAppLinks;

    /**
     * @param competitorAppLinksOrNull
     *            {@code null} if the server shall use its {@link CompetitorAppLinksConfiguration#getDefaultLinks()
     *            default links}
     */
    public SetCompetitorAppLinks(final Iterable<CompetitorAppLink> competitorAppLinksOrNull) {
        if (competitorAppLinksOrNull == null) {
            this.competitorAppLinks = null;
        } else {
            this.competitorAppLinks = new ArrayList<>();
            Util.addAll(competitorAppLinksOrNull, this.competitorAppLinks);
        }
    }

    /**
     * {@link #internalApplyTo(RacingEventService)} already replicates the effects
     */
    @Override
    public boolean isRequiresExplicitTransitiveReplication() {
        return false;
    }

    @Override
    public Void internalApplyTo(final RacingEventService toState) {
        toState.setCompetitorAppLinks(competitorAppLinks);
        return null;
    }

    @Override
    public RacingEventServiceOperation<?> transformClientOp(final RacingEventServiceOperation<?> serverOp) {
        return null;
    }

    @Override
    public RacingEventServiceOperation<?> transformServerOp(final RacingEventServiceOperation<?> clientOp) {
        return null;
    }
}
