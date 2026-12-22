package com.sap.sailing.domain.leaderboard.impl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.RaceColumn;
import com.sap.sailing.domain.leaderboard.LeaderboardRankComparison;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingRule;
import com.sap.sailing.domain.leaderboard.RankingResultDefinition;
import com.sap.sailing.domain.leaderboard.LeaderboardRankingRuleContext;

/**
 * Classifies an elimination ladder using explicit stage scopes, direct Qualification entitlements and
 * stage-local sporting rules. Only selected non-carry result columns establish a reached stage. Carry
 * entries and future assignments alone therefore cannot replace a Semifinal result by an unsailed Final.
 * Direct entrants remain protected by {@link DirectQualificationPromotions}, even without assignments.
 * <p>
 * Stages are ordered by sporting progression, not localized names. A stage rule receives the independent
 * Qualification comparator as a lazy fallback; it may count wins or compare a single race. This separates common
 * classification from stage scoring and allows independently supplied OSGi rules to reuse the mechanism.
 * The caller must place authoritative fleets first. Rebuild the owning calculation after correcting or
 * invalidating results; the rule stores definitions only, never mutable event evidence.
 */
public class EliminationStageRankingRule implements LeaderboardRankingRule {
    /**
     * A stage-specific sporting order. Call the supplied Qualification comparator only if the stage's
     * own criteria leave the pair tied: invoking it prepares the independent Qualification result on demand.
     * Zero preserves a genuine unresolved sporting tie.
     */
    @FunctionalInterface
    public interface StageOrder {
        int compare(LeaderboardRankingRuleContext context, List<RaceColumn> columns, Competitor first, Competitor second,
                Comparator<Competitor> qualification);
    }

    private final List<List<RaceColumn>> stages;
    private final List<StageOrder> orders;
    private final DirectQualificationPromotions promotions;
    private final List<StagePromotionConnection> connections;
    private final Predicate<RaceColumn> carryColumn;
    private final RankingResultDefinition<IndependentRankingResult> qualification;
    private final RankingResultDefinition<LadderEvidence> evidence;
    private final List<RankingResultDefinition<IndependentRankingResult>> stageResults;

    public EliminationStageRankingRule(final List<? extends List<RaceColumn>> stages, final List<StageOrder> orders,
            final DirectQualificationPromotions promotions, final List<StagePromotionConnection> connections,
            final List<RaceColumn> qualificationColumns, final Predicate<RaceColumn> carryColumn) {
        if (stages.size() != orders.size()) {
            throw new IllegalArgumentException("Each elimination stage requires one sporting order");
        }
        final List<List<RaceColumn>> copiedStages = new ArrayList<>();
        for (final List<RaceColumn> stage : stages) {
            copiedStages.add(Collections.unmodifiableList(new ArrayList<>(stage)));
        }
        this.stages = Collections.unmodifiableList(copiedStages);
        this.orders = Collections.unmodifiableList(new ArrayList<>(orders));
        this.promotions = promotions;
        this.carryColumn = carryColumn;
        this.connections = Collections.unmodifiableList(new ArrayList<>(connections));
        for (final StagePromotionConnection connection : this.connections) {
            if (connection.getDestinationStage() >= stages.size()) {
                throw new IllegalArgumentException("Promotion destination is outside the elimination ladder");
            }
        }
        final List<RaceColumn> opening = Collections.unmodifiableList(new ArrayList<>(qualificationColumns));
        this.qualification = new RankingResultDefinition<>(context -> IndependentRankingResult.qualification(context, opening));
        this.evidence = new RankingResultDefinition<>(this::prepareEvidence);
        final List<RankingResultDefinition<IndependentRankingResult>> results = new ArrayList<>();
        for (int stage = 0; stage < stages.size(); stage++) {
            final int stageIndex = stage;
            results.add(new RankingResultDefinition<>(context -> prepareStageResult(context, stageIndex)));
        }
        this.stageResults = Collections.unmodifiableList(results);
    }

    @Override
    public int compare(final LeaderboardRankingRuleContext context, final LeaderboardRankComparison comparison) {
        final Competitor first = comparison.getO1();
        final Competitor second = comparison.getO2();
        final LadderEvidence ladder = context.getResult(evidence);
        final int firstStage = context.getResult(ladder.reachedStages.get(first));
        final int secondStage = context.getResult(ladder.reachedStages.get(second));
        final int result;
        if (firstStage == secondStage) {
            result = firstStage < 0 ? context.getResult(qualification).compare(first, second)
                    : compareInStage(context, firstStage, first, second);
        } else {
            final int laterStage = Math.max(firstStage, secondStage);
            if (promotions.getNumberBypassing(laterStage, stages.size()) == 0) {
                result = Integer.compare(secondStage, firstStage);
            } else {
                final IndependentRankingResult opening = context.getResult(qualification);
                result = promotions.compareReachedStages(firstStage, secondStage, opening.getWorstRank(first),
                        opening.getWorstRank(second), stages.size());
            }
        }
        return result;
    }

    /**
     * Uses one event-wide stage-activation decision, avoiding pair-dependent live standings. Once a stage
     * has a non-carry result, its assigned sailors and sporting advancers belong to that stage even while
     * some individual scores are missing. Carries alone never activate it. All state is built locally
     * before publication. This scan neither ranks Qualification nor sorts any elimination stage.
     */
    private LadderEvidence prepareEvidence(final LeaderboardRankingRuleContext context) {
        final List<Competitor> population = new ArrayList<>();
        context.getCapturedLeaderboard().getCompetitors().forEach(population::add);
        final List<Boolean> activeStages = new ArrayList<>();
        final List<Set<Competitor>> observedMembers = new ArrayList<>();
        for (int stage = 0; stage < stages.size(); stage++) {
            boolean active = false;
            final Set<Competitor> observed = new HashSet<>();
            for (final RaceColumn column : stages.get(stage)) {
                if (!carryColumn.test(column)) {
                    for (final Competitor competitor : population) {
                        final boolean hasResult = hasRaceResult(context, competitor, column);
                        active |= hasResult;
                        if (hasResult || column.getFleetOfCompetitor(competitor) != null) {
                            observed.add(competitor);
                        }
                    }
                }
            }
            activeStages.add(active);
            observedMembers.add(Collections.unmodifiableSet(observed));
        }
        final Map<Competitor, RankingResultDefinition<Integer>> reached = new HashMap<>();
        for (final Competitor competitor : population) {
            reached.put(competitor, new RankingResultDefinition<>(calculation -> findReachedStage(calculation, competitor)));
        }
        return new LadderEvidence(activeStages, observedMembers, reached);
    }

    /** Searches backwards so known Final participation never requests results from earlier stages. */
    private int findReachedStage(final LeaderboardRankingRuleContext context, final Competitor competitor) {
        final LadderEvidence ladder = context.getResult(evidence);
        int result = -1;
        for (int stage = stages.size() - 1; stage >= 0; stage--) {
            if (participates(context, ladder, competitor, stage)) {
                result = stage;
                break;
            }
        }
        return result;
    }

    /** Actual assignments/results suffice; absent evidence still requires the original sporting entitlements. */
    private boolean participates(final LeaderboardRankingRuleContext context, final LadderEvidence ladder,
            final Competitor competitor, final int stage) {
        boolean result = false;
        if (ladder.activeStages.get(stage)) {
            if (ladder.observedMembers.get(stage).contains(competitor)) {
                result = true;
            } else {
                if (promotions.getNumberEnteringOrBypassing(stage, stages.size()) > promotions.getNumberBypassing(stage, stages.size())) {
                    final IndependentRankingResult opening = context.getResult(qualification);
                    result = opening.getBestRank(competitor) > promotions.getNumberBypassing(stage, stages.size())
                            && opening.getWorstRank(competitor) <= promotions.getNumberEnteringOrBypassing(stage, stages.size());
                }
                for (final StagePromotionConnection connection : connections) {
                    if (!result && connection.getDestinationStage() == stage) {
                        result = connection.promotes(competitor, context.getResult(stageResults.get(connection.getSourceStage())));
                    }
                }
            }
        }
        return result;
    }

    /** A complete source order is needed only when inferring an advancement into an active destination. */
    private IndependentRankingResult prepareStageResult(final LeaderboardRankingRuleContext context, final int stage) {
        final LadderEvidence ladder = context.getResult(evidence);
        final List<Competitor> members = new ArrayList<>();
        for (final Competitor competitor : ladder.reachedStages.keySet()) {
            if (participates(context, ladder, competitor, stage)) {
                members.add(competitor);
            }
        }
        return new IndependentRankingResult(members, (first, second) -> compareInStage(context, stage, first, second));
    }

    private int compareInStage(final LeaderboardRankingRuleContext context, final int stage,
            final Competitor first, final Competitor second) {
        return orders.get(stage).compare(context, stages.get(stage), first, second,
                (a, b) -> context.getResult(qualification).compare(a, b));
    }

    private boolean hasRaceResult(final LeaderboardRankingRuleContext context, final Competitor competitor, final RaceColumn column) {
        return !carryColumn.test(column) && context.getTotalPoints(competitor, column) != null
                && context.getScoringScheme().isValidInNetScore(context.getCapturedLeaderboard(), column,
                        competitor, context.getTimePoint());
    }

    /**
     * Calculation-local facts about which elimination stages have started and who is explicitly in them.
     * For example, one valid Semifinal race score activates the Semifinal for all its assigned sailors,
     * including sailors whose live scores have not arrived yet. A Final assignment or carried win alone
     * does not activate the Final: at least one non-carry race result must exist. This event-wide decision
     * prevents pair-dependent stage classification during a live leaderboard update.
     * <p>
     * {@code observedMembers} records assignments and valid results, not inferred direct entrants or
     * advancers. Each entry in {@code reachedStages} is an unevaluated definition resolved through
     * {@link LeaderboardRankingRuleContext#getResult}; {@link #findReachedStage} first checks the latest
     * active stage. Thus two known finalists can be compared without preparing Qualification or sorting
     * Quarterfinal and Semifinal results. Missing membership is resolved by {@link #participates} using
     * {@link DirectQualificationPromotions} and {@link StagePromotionConnection}, retaining their sporting
     * rank bounds rather than guessing from display order. A stage's complete {@link IndependentRankingResult}
     * is requested separately only when an advancement decision needs it.
     * <p>
     * All collections are read-only before publication. Completed dependent values belong to the owning
     * calculation's resolver, not this object or the reusable rule. A new calculation after corrections
     * or result removal therefore rebuilds activation and membership without reusing stale entitlements.
     */
    private static class LadderEvidence {
        private final List<Boolean> activeStages;
        private final List<Set<Competitor>> observedMembers;
        private final Map<Competitor, RankingResultDefinition<Integer>> reachedStages;

        private LadderEvidence(final List<Boolean> activeStages, final List<Set<Competitor>> observedMembers,
                final Map<Competitor, RankingResultDefinition<Integer>> reachedStages) {
            this.activeStages = Collections.unmodifiableList(new ArrayList<>(activeStages));
            this.observedMembers = Collections.unmodifiableList(new ArrayList<>(observedMembers));
            this.reachedStages = Collections.unmodifiableMap(new HashMap<>(reachedStages));
        }
    }
}
