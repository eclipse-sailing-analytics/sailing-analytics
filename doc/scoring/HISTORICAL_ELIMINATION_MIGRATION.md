# Further migration of historical iQFOiL and Formula Kite

Assessment for the 21 December 2026 review, against `bug5788` at `27e927d84d0`.
This describes a proposed next implementation step, not a completed migration
or new equivalence-test result.

## Recommendation and existing progress

**Confirmed scope decision:** continue reviewing the existing `bug5788` for main
with Fortaleza as the priority, retaining completed LowPoint migrations, shared
historical helpers/repairs, new presets and the Kiel/Vilamoura rollout. Defer the
two further historical migrations described here until after that delivery.
If the confirmed Fortaleza rules require ties to use Semifinal/Quarterfinal
classification instead of always Qualification, implement that specific rule
for the event; complete historical migration is not a prerequisite.

The public deferral plan and retained branch/rollout scope are recorded on
[#5788](https://github.com/eclipse-sailing-analytics/sailing-analytics/issues/5788#issuecomment-7920484393).

**22 December performance update:** the branch-introduced quadratic independent-
result matrix has been replaced with sorted sporting tie intervals, and the Olympic
ladder now requests Qualification ranking on demand. See
[Independent ranking performance](INDEPENDENT_RANKING_PERFORMANCE.md) for actual
measurements, overhead and source-comparator limits. Roundoff-scale divergence is
set aside. The unrelated inherited tracked-rank/preparation costs are deferred P3
issues #6384/#6385, not prerequisites for this delivery or the later migrations.

Proceed with two separately verifiable migrations: old iQFOiL first, then the
two-heat Formula Kite format. They are useful tests of the framework's reuse,
but neither is an unchanged-parameter substitution into the 2026 Olympic preset.

Both historical formats already select composed `LeaderboardRankingPolicy` sequences.
`EliminationLeaderboardRankingRules` retains bridges to their scheme callbacks:
iQFOiL's promotion-aware point comparison and recursive preceding-stage fallback,
and Kite's heat comparison and Opening fallback. Shared implementations already
include `DirectQualificationPromotions`, `WinBasedStageRanking`,
`ReverseRaceColumnComparison` and `HeatStageRanking`.

The next step should replace those remaining callback-dependent implementations
with explicit result dependencies and reusable rules. Keep existing preset
identities, serialized scheme fields/identities, score conversion, penalty
handling and public subclass callback compatibility. No event-schema or editor
change is necessary for scheme-owned runtime compositions.

## Old iQFOiL: ordered stages with preceding-classification fallback

For the usual top-ten, one-direct-finalist format:

| Source | Destination |
|---|---|
| Qualification rank 1 | Grand Final |
| Qualification ranks 2–3 | Semifinal |
| Qualification ranks 4–10 | Quarterfinal |
| Quarterfinal ranks 1–2 | Semifinal |
| Semifinal ranks 1–2 | Grand Final |

The existing promotion parameters are `[2,1]`: two direct Semifinal entrants and
one direct Grand Final entrant. The second persisted preset uses `[2,2]`; cover
it too. Do not impose an extra top-ten validation on historical configurations.

Each normal Medal stage is a single points-scored race. More generally the
historical implementation consumes authoritative Series resets, factors and
discard settings, so extracting it must retain their actual effect.

The important dependent result is the **whole-field classification before the
stage**, including competitors entitled to bypass earlier racing. A Grand Final
tie uses the classification before the Grand Final; a Semifinal tie uses the
classification before the Semifinal; a Quarterfinal tie reaches Qualification.
It is not merely the preceding race's finish order or its participant-only result.

Example: two Grand Finalists came through the Semifinal; the Qualification winner
bypassed it. If all three receive equal penalty scores in the Grand Final, the
direct finalist retains the precedence they had before it. Among the other two,
Semifinal classification decides even if Qualification preferred the opposite
order. `testRankingSurfersTiedInGrandFinalBasedOnPreviousSeries` already exercises
the bypass aspect; the recursive Semifinal/Quarterfinal example exercises nested
ties and penalties.

Use separate calculation-local result definitions for these earlier
classifications, depending only on earlier scopes. Select that fallback explicitly
in the stage rule. Preserve lazy evaluation and historical participation/null-score
behavior. Replacing recursive comparator construction with eager all-pair results
is not automatically a performance improvement; measure the changed path.

## Old Formula Kite: parallel heat results feeding one Final

The existing fixture models Qualification ranks 3,6,7,10 in heat 1 and 4,5,8,9
in heat 2; ranks 1–2 bypass both and enter the Final. Each heat winner advances
to the Final. These are two parallel sources, not successive elimination stages.

- Each heat and the Final race to three wins. Entered carry credits are normally
  `2,1,0,0` within each heat, and `2,1,0,0` in the Final (the Qualification leaders
  carry two and one respectively). Carries and assignments remain supplied inputs.
- Within a heat: wins including carries, then race scores from last to first,
  then the independent Opening comparison under the selected historical preset.
- Between heats: compare positions within their own heat, then Opening order
  for equal heat positions. Two wins for heat 1's runner-up do not by themselves
  outrank zero wins for heat 2's runner-up.
- Preserve both full-A8 and A8.2-only Opening variants.

Reuse `WinBasedStageRanking` for each heat/Final and `HeatStageRanking` for the
historical combined Semifinal classification. Advancement should reference the
winner of each individual heat, rather than take the two highest win totals or
model heat 2 as later than heat 1. Bind heat populations from their actual fleets,
not from localized Series names. Retain ordinary race-score cells and win totals.

## Why the new Olympic ladder is not a drop-in replacement

`EliminationStageRankingRule` currently supplies full-A8 Qualification internally,
passes only that fallback to stage orders, excludes carries from stage activation,
and identifies promotion sources by a linear stage index. Extending the shared
implementation needs explicit choices for source-result/policy binding,
preceding-classification fallback, parallel heat sources and activation/participation.
Keep defaults for existing 2026 callers unchanged.

Concrete compatibility traps:

1. **Historical Kite infers the reached stage from non-null scores, including
   carry entries.** Opening rank establishes sporting entitlement; entering the
   carry does not create that right. The 2026 ladder represents direct rights
   separately and activates stage-result classification from any valid non-carry
   result, including a live provisional result. It does not require every entrant
   to have a score or the race to be completed.
2. **Historical Qualification positions include terminal display ordering.**
   `AbstractLeaderboardTotalRankCalculation` sorts all competitors to build its
   Opening rank map. The old heat helper likewise uses sequential sorted positions.
   Replacing those with `IndependentRankingResult`'s unresolved sporting bounds
   can change advancement-boundary cases. Preserve historical resolved positions
   through an explicit compatibility adapter, separate from display-free sporting
   results; any change of that behavior needs its own decision and tests.
3. **Historical Kite includes carry columns in reverse-score tie evidence.**
   It also uses tracked finish order to break equal effective scores when deciding
   a race win, and adds 1.1 for its standard/scoring penalties. The 2026 win and
   effective-rank rules are different.
4. **The old Kite scorer has no first-to-three truncation of supplied scores.**
   Its heat helper scans the Series columns; its test race generator stops adding
   races when somebody reaches three wins. Introducing `FirstToWinRaceScope` would
   change behavior if later scores exist. Selected prefixes and whole-Series reads
   also need explicit differential coverage.

**Clarifications after Axel's follow-up:** a tie crossing an advancement boundary
does not establish either tied sailor's automatic berth; it is not a decision to
eliminate both. Actual destination assignments/results are also honored once the
destination is active. A sporting resolution must establish any missing berth.
The old carry-inclusive reverse scope describes code, not a separately justified
sporting criterion, and may be redundant after wins/sailed-score comparisons.
Its intended sequence should reach Opening order immediately after exhausting
sailed-race comparisons. Track carry-as-race comparison as a potential historical
defect, establish a concrete result-changing case and separate any correction
from the behavior-preserving migration.
This investigation is tracked separately as P3
[#6383](https://github.com/eclipse-sailing-analytics/sailing-analytics/issues/6383).
Scores after a heat's first-to-three termination are erroneous histories; handling
them differently is not a reason to delay Fortaleza. Each parallel heat has its
own termination point.

## Demonstrating unchanged behavior

Pin the before version to `27e927d84d0`, which already includes the authorized
iQFOiL fallback repair. Preserve that implementation independently of the new
helpers: simply disabling `getLeaderboardRankingPolicy()` on a rewritten scheme can leave
both sides of a differential test calling the same changed code.

Compare every ordered competitor pair, whole-field order, totals, discards and
viewer cells across before/after implementations. Exercise registration only,
carry only, every race prefix, partial live scores, missing individual scores,
all scores removed/re-entered, historical time, corrections, penalties, ties at
advancement boundaries and both competitor insertion orders. For Kite, include
unequal heat lengths, independently finished/unsailed heats, equal and unequal
win totals across heats, both Opening policies and scores after the win target.

Existing foundations:

- Four full-field iQFOiL stage/penalty examples in `LeaderboardScoringAndRankingTest`.
- Seven promotion tests in
  `LowPointWithEliminatingMedalSeriesPromotingOneToFinalAndTwoToSemifinalTest`.
- `EliminatingMedalSeriesFallbackTest` for both persisted promotion variants.
- Seven historical Kite tests in `LeaderboardScoringAndRankingForLowPointThreeMedalWinsTest`,
  including unequal heat lengths and race/Opening ties. Add deterministic cases;
  its unseeded shuffled histories are not an exhaustive equivalence proof.
- `LowPointRankingCompositionTest` for callback/composition comparisons; extend
  it to actual multi-stage and two-heat regattas, beyond its existing broad probes.
- Frozen production replays `windsurf-2024-qn-men`, `polish-2025-49erfx`,
  `kite-2024-qn-women` and `kite-2023-a82`.

Those four production fixtures are a starting set, not a complete inventory of
affected historical events. Inventory uses of all four preset identities and
extend the replay set to their distinct stage/configuration cases before switching
their implementations; retain capture provenance and original expected results.

Existing green results establish a useful baseline, not proof of a future rewrite.
Retain the Olympic/SCL/dinghy and callback regressions as shared-component checks.
Review callback and lock dependencies if result evaluation changes; the former
Opening rank supplier holds a monitor while constructing/comparing its result.
