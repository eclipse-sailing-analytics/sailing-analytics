package com.sap.sailing.domain.leaderboard.impl;

/**
 * Independently reusable decisions in a leaderboard's ordered ranking policy. Each decision returns
 * zero when the next rule should be tried. Scope and applicability are part of the rule: Medal best
 * scores use only scoring, non-carry Medal columns and are tried only for multiple Medal results;
 * overall best scores use all valid total points. Neither rule chooses a new discard budget.
 * <p>
 * Rules consume {@link RankComparison} evidence through a calculation-local context. In particular,
 * authoritative fleet order must be tried first because it can stop score preparation early, whereas
 * provisional fleet order follows Medal-stage precedence. Stable display order is a presentation
 * fallback and does not implement shared sporting ranks.
 */
enum LeaderboardRankingRule {
    AUTHORITATIVE_FLEETS {
        @Override
        int compare(final ComposedLeaderboardTotalRankCalculation calculation, final RankComparison scores) {
            return scores.result;
        }
    },
    LATEST_MEDAL_STAGE {
        @Override
        int compare(final ComposedLeaderboardTotalRankCalculation calculation, final RankComparison scores) {
            return -Integer.compare(scores.zeroBasedIndexOfLastMedalSeriesInWhichO1Scored,
                    scores.zeroBasedIndexOfLastMedalSeriesInWhichO2Scored);
        }
    },
    PROVISIONAL_FLEETS {
        @Override
        int compare(final ComposedLeaderboardTotalRankCalculation calculation, final RankComparison scores) {
            return scores.defaultFleetBasedComparisonResult;
        }
    },
    PARTICIPATION {
        @Override
        int compare(final ComposedLeaderboardTotalRankCalculation calculation, final RankComparison scores) {
            return compareParticipation(scores.o1Scores.size(), scores.o2Scores.size());
        }
    },
    TOTAL_POINTS {
        @Override
        int compare(final ComposedLeaderboardTotalRankCalculation calculation, final RankComparison scores) {
            return calculation.scoringScheme.getScoreComparator(calculation.nullScoresAreBetter)
                    .compare(scores.o1ScoreSum, scores.o2ScoreSum);
        }
    },
    MEDAL_POINTS {
        @Override
        int compare(final ComposedLeaderboardTotalRankCalculation calculation, final RankComparison scores) {
            return calculation.scoringScheme.getScoreComparator(calculation.nullScoresAreBetter)
                    .compare(scores.o1MedalRaceScoreSum, scores.o2MedalRaceScoreSum);
        }
    },
    MEDAL_BEST_SCORES {
        @Override
        int compare(final ComposedLeaderboardTotalRankCalculation calculation, final RankComparison scores) {
            return calculation.compareByBestScores(scores, ScoreScope.SCORING_MEDAL_RACES);
        }
    },
    OVERALL_BEST_SCORES {
        @Override
        int compare(final ComposedLeaderboardTotalRankCalculation calculation, final RankComparison scores) {
            return calculation.compareByBestScores(scores, ScoreScope.ALL_VALID_RACES);
        }
    },
    LAST_RACE {
        @Override
        int compare(final ComposedLeaderboardTotalRankCalculation calculation, final RankComparison scores) {
            return RaceScoreTieBreaking.compareByLastRace(scores.o1TotalPoints, scores.o2TotalPoints,
                    calculation.scoringScheme, calculation.nullScoresAreBetter);
        }
    },
    STABLE_DISPLAY_ORDER {
        @Override
        int compare(final ComposedLeaderboardTotalRankCalculation calculation, final RankComparison scores) {
            return calculation.compareByArbitraryButStableCriteria(scores.o1, scores.o2);
        }
    };

    enum ScoreScope {
        ALL_VALID_RACES, SCORING_MEDAL_RACES
    }

    /** Having no scores is worse than having any; different positive counts do not decide the order. */
    static int compareParticipation(final int numberOfScores1, final int numberOfScores2) {
        return Integer.signum(numberOfScores2) - Integer.signum(numberOfScores1);
    }

    abstract int compare(ComposedLeaderboardTotalRankCalculation calculation, RankComparison scores);
}
