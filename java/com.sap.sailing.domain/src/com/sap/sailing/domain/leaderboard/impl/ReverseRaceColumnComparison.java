package com.sap.sailing.domain.leaderboard.impl;

import java.util.Comparator;
import java.util.List;
import java.util.function.BiFunction;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sse.common.Util;

/**
 * Compares two competitors in the same ordered sequence of race columns, from last to first.
 * Unlike the legacy positional Appendix A8.2 helper, missing values remain attached to their columns:
 * a result in Final race 3 is never compared with the opponent's result in Final race 2.
 * The caller chooses the scope (including or excluding carry columns) and the value's sporting meaning.
 * Effective race ranks and corrected points must therefore be supplied deliberately, not confused with
 * the displayed zero/one win contribution. The supplied comparator decides missing-value and tie semantics.
 */
public class ReverseRaceColumnComparison {
    private ReverseRaceColumnComparison() {
    }

    /** Returns the first non-zero decision, or zero when every selected column remains tied. */
    public static <T> int compare(final Iterable<? extends RaceColumn> columns, final Competitor first,
            final Competitor second, final BiFunction<Competitor, RaceColumn, T> values,
            final Comparator<T> comparator) {
        final List<? extends RaceColumn> ordered = Util.asList(columns);
        int result = 0;
        for (int index = ordered.size() - 1; index >= 0 && result == 0; index--) {
            final RaceColumn column = ordered.get(index);
            result = comparator.compare(values.apply(first, column), values.apply(second, column));
        }
        return result;
    }
}
