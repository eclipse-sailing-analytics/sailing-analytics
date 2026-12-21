package com.sap.sailing.domain.leaderboard.impl;

import java.util.function.IntUnaryOperator;

/**
 * Immutable direct-entry counts for an elimination ladder, ordered from its earliest stage to its last.
 * Entries describe competitors advancing directly from Qualification, not competitors winning promotion
 * by racing an earlier elimination stage. For example {@code [5,3,2]} binds Qualification ranks 6–10 to
 * Quarterfinal, 3–5 to Semifinal and 1–2 to Final. Earlier stages may be omitted: the historical iQFOiL
 * parameter {@code [2,1]} binds two competitors to Semifinal and one to Grand Final.
 * <p>
 * Ranking uses cumulative cutoffs to protect competitors bypassing an unsailed stage. This component
 * does not register competitors or award carry scores. The caller supplies a sporting Qualification
 * rank, and must not substitute an arbitrary display ordering for unresolved Qualification ties.
 */
public class DirectQualificationPromotions {
    private final int[] counts;

    public DirectQualificationPromotions(final int[] counts) {
        this.counts = counts.clone();
        for (final int count : this.counts) {
            if (count < 0) {
                throw new IllegalArgumentException("Direct promotion counts must be non-negative");
            }
        }
    }

    /** Number of Qualification leaders entering strictly later stages; stage indices are zero-based. */
    public int getNumberBypassing(final int stageIndex, final int stageCount) {
        return sumFrom(stageIndex + 1 - (stageCount - counts.length));
    }

    /** Number of Qualification leaders entering this stage or a later one. */
    public int getNumberEnteringOrBypassing(final int stageIndex, final int stageCount) {
        return sumFrom(stageIndex - (stageCount - counts.length));
    }

    private int sumFrom(final int firstIndex) {
        int result = 0;
        for (int index = Math.max(/* a */ 0, firstIndex); index < counts.length; index++) {
            result += counts[index];
        }
        return result;
    }

    /**
     * Compares different reached stages while protecting direct entrants. A later stage normally ranks
     * better; the exception is an opponent who bypassed it through their Qualification entitlement.
     * Equal reached stages are left for their own result rule. A reached index of -1 means Qualification.
     */
    public int compareReachedStages(final int firstStage, final int secondStage, final int firstQualificationRank,
            final int secondQualificationRank, final int stageCount) {
        return compareReachedStages(firstStage, secondStage, firstQualificationRank, secondQualificationRank,
                stage -> getNumberBypassing(stage, stageCount));
    }

    /**
     * The same protection decision with caller-defined stage identities/cutoffs. Historical schemes use this
     * overload to retain virtual cutoff callbacks and their original regatta Series indices.
     */
    public static int compareReachedStages(final int firstStage, final int secondStage, final int firstQualificationRank,
            final int secondQualificationRank, final IntUnaryOperator numberBypassing) {
        final int result;
        if (firstStage > secondStage) {
            result = secondQualificationRank <= numberBypassing.applyAsInt(firstStage) ? 1 : -1;
        } else if (secondStage > firstStage) {
            result = firstQualificationRank <= numberBypassing.applyAsInt(secondStage) ? -1 : 1;
        } else {
            result = 0;
        }
        return result;
    }
}
