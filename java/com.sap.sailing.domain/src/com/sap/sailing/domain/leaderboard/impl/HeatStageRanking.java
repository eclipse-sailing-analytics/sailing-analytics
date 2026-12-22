package com.sap.sailing.domain.leaderboard.impl;

import java.util.Comparator;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.ToIntFunction;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.Fleet;
import com.sap.sse.common.Util;

/**
 * Combines parallel elimination heats without comparing their raw win counts across fleets. Sailors in
 * the same heat use its supplied sporting order. Sailors in different heats compare their positions
 * within their own heat, followed by an explicitly supplied cross-heat fallback (historically Opening
 * ranking). For example, heat A's runner-up and heat B's runner-up are compared by Opening, even if
 * one won two races and the other won none.
 * <p>
 * The caller supplies the authoritative heat population and order. Historical Kite uses sequential
 * sorted positions here, including its established terminal tie policy. Formats preserving unresolved
 * sporting ties should instead supply their independent sporting-rank evidence to a suitable rule;
 * a display-sorted position must not become a promotion entitlement. Missing fleet assignments retain
 * the historical last-place treatment and are reported through the caller's diagnostic callback.
 */
public class HeatStageRanking {
    private HeatStageRanking() {
    }

    public static int compare(final Competitor first, final Competitor second, final Function<Competitor, Fleet> heat,
            final Function<Fleet, Iterable<Competitor>> population, final Comparator<Competitor> inHeatOrder,
            final Comparator<Competitor> fallback, final BiConsumer<Competitor, Competitor> missingHeat) {
        return comparePrepared(first, second, heat, competitor -> rank(competitor, population.apply(heat.apply(competitor)), inHeatOrder),
                inHeatOrder, fallback, missingHeat);
    }

    /** Uses previously prepared sequential heat positions, preserving the same within-heat and fallback rules. */
    public static int comparePrepared(final Competitor first, final Competitor second, final Function<Competitor, Fleet> heat,
            final ToIntFunction<Competitor> rank, final Comparator<Competitor> inHeatOrder,
            final Comparator<Competitor> fallback, final BiConsumer<Competitor, Competitor> missingHeat) {
        final Fleet firstHeat = heat.apply(first);
        final Fleet secondHeat = heat.apply(second);
        final int result;
        if (firstHeat == secondHeat) {
            result = inHeatOrder.compare(first, second);
        } else {
            final int heatComparison;
            if (firstHeat == null) {
                missingHeat.accept(first, second);
                heatComparison = 1;
            } else if (secondHeat == null) {
                missingHeat.accept(second, first);
                heatComparison = -1;
            } else {
                heatComparison = Integer.compare(rank.applyAsInt(first), rank.applyAsInt(second));
            }
            if (heatComparison == 0) {
                result = fallback.compare(first, second);
            } else {
                result = heatComparison;
            }
        }
        return result;
    }

    private static int rank(final Competitor competitor, final Iterable<Competitor> population,
            final Comparator<Competitor> comparator) {
        final List<Competitor> sailors = Util.asList(population);
        sailors.sort(comparator);
        return sailors.indexOf(competitor) + 1;
    }
}
