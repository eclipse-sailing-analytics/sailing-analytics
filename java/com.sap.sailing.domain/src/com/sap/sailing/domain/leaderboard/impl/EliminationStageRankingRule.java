package com.sap.sailing.domain.leaderboard.impl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
 * Qualification result as its fallback; it may count wins or compare a single race. This separates common
 * classification from stage scoring and allows independently supplied OSGi rules to reuse the mechanism.
 * The caller must place authoritative fleets first. Rebuild the owning calculation after correcting or
 * invalidating results; the rule stores definitions only, never mutable event evidence.
 */
public class EliminationStageRankingRule implements LeaderboardRankingRule {
    /** A stage-specific sporting order. Zero preserves a genuine unresolved sporting tie. */
    @FunctionalInterface
    public interface StageOrder {
        int compare(LeaderboardRankingRuleContext context, List<RaceColumn> columns, Competitor first, Competitor second,
                IndependentRankingResult qualification);
    }

    private final List<List<RaceColumn>> stages;
    private final List<StageOrder> orders;
    private final DirectQualificationPromotions promotions;
    private final List<StagePromotionConnection> connections;
    private final Predicate<RaceColumn> carryColumn;
    private final RankingResultDefinition<IndependentRankingResult> qualification;
    private final RankingResultDefinition<LadderEvidence> evidence;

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
    }

    @Override
    public int compare(final LeaderboardRankingRuleContext context, final LeaderboardRankComparison comparison) {
        final Competitor first = comparison.getO1();
        final Competitor second = comparison.getO2();
        final LadderEvidence ladder = context.getResult(evidence);
        final IndependentRankingResult opening = ladder.qualification;
        final int firstStage = ladder.reachedStages.get(first);
        final int secondStage = ladder.reachedStages.get(second);
        final int stageComparison = promotions.compareReachedStages(firstStage, secondStage, opening.getWorstRank(first),
                opening.getWorstRank(second), stages.size());
        final int result;
        if (stageComparison == 0) {
            result = firstStage < 0 ? opening.compare(first, second)
                    : ladder.results.get(firstStage).compare(first, second);
        } else {
            result = stageComparison;
        }
        return result;
    }

    /**
     * Uses one event-wide stage-activation decision, avoiding pair-dependent live standings. Once a stage
     * has a non-carry result, its assigned sailors and sporting advancers belong to that stage even while
     * some individual scores are missing. Carries alone never activate it. All state is built locally
     * before publication, and dependent Qualification is requested through the cycle-checked resolver.
     */
    private LadderEvidence prepareEvidence(final LeaderboardRankingRuleContext context) {
        final IndependentRankingResult opening = context.getResult(qualification);
        final Map<Competitor, Integer> reached = new HashMap<>();
        final List<IndependentRankingResult> results = new ArrayList<>();
        for (final Competitor competitor : context.getCapturedLeaderboard().getCompetitors()) {
            reached.put(competitor, /* value */ -1);
        }
        for (int stage = 0; stage < stages.size(); stage++) {
            boolean active = false;
            for (final RaceColumn column : stages.get(stage)) {
                for (final Competitor competitor : reached.keySet()) {
                    active |= hasRaceResult(context, competitor, column);
                }
            }
            final List<Competitor> members = new ArrayList<>();
            if (active) {
                for (final Competitor competitor : reached.keySet()) {
                    boolean participates = opening.getBestRank(competitor) > promotions.getNumberBypassing(stage, stages.size())
                            && opening.getWorstRank(competitor) <= promotions.getNumberEnteringOrBypassing(stage, stages.size());
                    for (final RaceColumn column : stages.get(stage)) {
                        participates |= hasRaceResult(context, competitor, column)
                                || (!carryColumn.test(column) && column.getFleetOfCompetitor(competitor) != null);
                    }
                    for (final StagePromotionConnection connection : connections) {
                        if (connection.getDestinationStage() == stage) {
                            participates |= connection.promotes(competitor, results.get(connection.getSourceStage()));
                        }
                    }
                    if (participates) {
                        members.add(competitor);
                        reached.put(competitor, stage);
                    }
                }
            }
            final int stageIndex = stage;
            results.add(new IndependentRankingResult(members, (first, second) -> orders.get(stageIndex)
                    .compare(context, stages.get(stageIndex), first, second, opening)));
        }
        return new LadderEvidence(opening, reached, results);
    }

    private boolean hasRaceResult(final LeaderboardRankingRuleContext context, final Competitor competitor, final RaceColumn column) {
        return !carryColumn.test(column) && context.getTotalPoints(competitor, column) != null
                && context.getScoringScheme().isValidInNetScore(context.getCapturedLeaderboard(), column,
                        competitor, context.getTimePoint());
    }

    private static class LadderEvidence {
        private final IndependentRankingResult qualification;
        private final Map<Competitor, Integer> reachedStages;
        private final List<IndependentRankingResult> results;

        private LadderEvidence(final IndependentRankingResult qualification, final Map<Competitor, Integer> reachedStages,
                final List<IndependentRankingResult> results) {
            this.qualification = qualification;
            this.reachedStages = Collections.unmodifiableMap(new HashMap<>(reachedStages));
            this.results = Collections.unmodifiableList(new ArrayList<>(results));
        }
    }
}
