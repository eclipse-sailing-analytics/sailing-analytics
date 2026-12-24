# Whole-branch #5788 review, starting with ordinary LowPoint

Updated 22 December 2026. **This is a review guide, not a completed review.** Start
without assuming familiarity with the refactoring: build an overall understanding,
then follow the source and examples. The shared refactoring and ordinary LowPoint
changes still await full review. Passing tests and earlier authorization to implement
or publish do not mark any section below as approved.

## First understand what is being separated

A leaderboard needs both **scores** and an **order of competitors**. LowPoint usually
awards one point for first place, two for second, and so on, then ranks lower totals
ahead of higher totals. But a total alone is insufficient: Gold and Silver fleets,
Medal participation, missing scores and ties can all affect the order.

Before this refactoring, `LeaderboardTotalRankComparator` did two jobs together:
it prepared the scores needed to compare two competitors, and it worked through a
nested decision sequence, calling methods on the scoring scheme for specialized
decisions. A subclass could change those callbacks, but understanding the resulting
order required following both the comparator's sequence and the scheme's overrides.

The branch separates those responsibilities:

1. **Prepare the inputs.** Keep the existing selected races, score corrections,
   factors and discard decisions. The shared calculation captures score cells once
   and builds the relevant evidence for each pair, such as their sums and Medal scores.
2. **Describe the decision sequence.** A `LeaderboardRankingPolicy` is an ordered
   list of ranking rules supplied by the scoring scheme. For example, ordinary
   LowPoint compares totals before trying best-score and last-race tie-breaks.
3. **Execute that sequence.** A rule compares the prepared evidence for A and B.
   Negative means A ranks ahead, positive means B ranks ahead, and zero asks the
   next rule. The first deciding rule ends the comparison.

This is what **composition** means here: assemble the ranking procedure from named
rules rather than encode every preset's procedure through nested overrides. It does
not move ownership of configured factors or discards into those ranking rules.
For schemes that have not opted in, a legacy adapter still executes the callback
sequence. Both execution paths use the same extracted preparation code.

An ordinary example is enough to see the distinction: A's scores `[1,4]` and B's
`[2,3]` both total 5. Preparation supplies these values. The total-points rule leaves
the comparison undecided. LowPoint's best-score rule then prefers A's 1 to B's 2.
LowPointA82Only omits that rule, so the last-race rule prefers B's 3 to A's 4. The
policy changes which decision comes next; the score cells themselves stay the same.

Terminology used below:

- **Total points** in the API are a column's unweighted points after applicable
  correction/penalty input; **net points** are its contribution after scaling and
  discarding. An overall accumulated sum is a third, distinct quantity.
- **Context** is the calculation's access to its selected columns, time, scheme and
  prepared inputs. **Pair evidence** holds what was prepared specifically for A and B.
- **A8.1** means best-score tie-breaking; **A8.2** means last-race, then preceding-
  race tie-breaking, from Appendix A of the Racing Rules of Sailing. Exact implemented
  scopes and retained edge cases are explained in section 3.
- **Independent result**, needed later for elimination formats, means ranking a
  source stage such as Qualification under its own policy before using that result
  for promotion or a Finals tie. Ordinary LowPoint is the starting point; understanding
  the Olympic ladder is not a prerequisite for sections 1–4.

## 1. Establish the comparison and the review scope

The main baseline used here is `4d690aa9ffde34114844bc73c7ecb20360fd1c00`. At this
checkpoint it is also the merge base of `eclipse/main` and `bug5788`. Review the
**entire branch difference**, not only the latest Qualification-laziness commit:

```sh
git diff --stat 4d690aa9ffde34114844bc73c7ecb20360fd1c00..bug5788
git diff --name-status 4d690aa9ffde34114844bc73c7ecb20360fd1c00..bug5788
git diff 4d690aa9ffde34114844bc73c7ecb20360fd1c00..bug5788 -- <path>
```

Read final branch source alongside main. Intermediate commits explain provenance
but can contain implementations subsequently replaced. In particular, the all-pairs
matrix and eager Olympic Qualification ranking were introduced on this branch and
subsequently repaired. They were not inherited main behavior.

Production sources below are under
`java/com.sap.sailing.domain/src/com/sap/sailing/domain/leaderboard/`;
implementation classes are in `impl/`. Tests are under
`java/com.sap.sailing.domain.test/src/com/sap/sailing/domain/test/`.

## 2. Trace the old and new calculation paths

Start with main's `LeaderboardTotalRankComparator`, then these branch files:

| Read in order | Responsibility and comparison to main |
|---|---|
| [LeaderboardTotalRankComparator][comparator] | Public constructors and protected hooks remain; `compare` delegates to one owned calculation. |
| [LeaderboardTotalRankCalculation][factory] | Selects the scheme's optional policy once. Present policy chooses composition; absent policy chooses the legacy adapter. It does not select implementations from a central scheme-class catalogue. |
| [AbstractLeaderboardTotalRankCalculation][preparation] | Holds the extracted constructor-time score/discard caches and pair-specific preparation, including fleets, sums, resets and Medal evidence. Both paths use this code. |
| [LeaderboardRankComparisonImpl][comparison] and [LeaderboardRankComparison][comparison-api] | Carry the prepared pair evidence as ordered, repeatable `Iterable` sequences without getter wrappers. Rules and legacy callbacks must not mutate evidence. Total versus net scores have explicit meanings. |
| [LegacyLeaderboardTotalRankCalculation][legacy] | Retains the old nested scoring-scheme callback sequence, including optional wins/carry, latest-regatta and other-leaderboard fallbacks. Compare this directly with main's decision tail. |
| [ComposedLeaderboardTotalRankCalculation][composed] | Executes the scheme-supplied rules in order and returns the first non-zero result unchanged. Exceptions propagate. |

**Review checkpoint, 23 December:** Axel has reviewed the legacy calculation and
considers it equivalent to the old `LeaderboardTotalRankComparator` implementation.
The subsequent agreed API simplification exposes score sequences as `Iterable` and
removes getter-level unmodifiable wrappers and `readOnlyScoreLists`. The no-mutation
contract for rules is documented rather than enforced by a view. `Util.listIterator`
(with and without an index) and `Util.listIteratorAtEnd` keep backward traversal
behind the iterable API: lists supply their own cursors directly; other finite
iterables are copied once. The follow-up also generalizes legacy `ScoringScheme`
callbacks and their overrides to `Iterable`, removing callback-boundary list
conversions and the legacy best-score wrappers. Callback ordering and sporting
decisions are preserved; collection-specific signatures and mutation restrictions
are deliberately replaced by the shared iterable contract. Medal total values are
still resolved once before the best-score callback to preserve repeated reads and
supplier timing. This checkpoint covers the legacy equivalence assessment, not
completion of the whole branch review.

```text
constructor
  -> scheme.getLeaderboardRankingPolicy(configuration context)
  -> select legacy or composed calculation
  -> eagerly prepare authoritative discards and total/net score cells

compare(A, B)
  -> prepare pair evidence from cached cells and comparison-time model inputs
  -> legacy callback sequence OR supplied ranking-rule sequence
  -> stop at the first deciding criterion
  -> display fallback only if configured and all sporting rules remain tied
```

Review these distinctions in the actual code:

- **Captured versus virtual leaderboard:** constructor preparation uses the captured
  object. The `this::getLeaderboard` supplier must not invoke a subclass override
  before that subclass has initialized. Comparison-time carried points, validity
  and fleet membership retain their existing access paths.
- **Scope:** selected columns control both cached scores and discard selection.
  A four-race prefix must not inherit a fifth race's discard allowance.
- **Two preparation phases:** the constructor captures all selected score cells.
  Later, a decisive fleet comparison can stop building *pair evidence*. It does
  not retrospectively avoid the constructor's score reads.
- **`startsWithZeroScore`:** remember a reset boundary for each competitor, then
  reset their accumulated total immediately before their next valid non-null net
  score. Zero is a score and triggers the reset; missing/invalid values do not.
  This changes the sum, not stored cells or the lists used by later criteria.
- **Lifetime:** scores/discards are captured per comparator, but this is not an
  atomic snapshot of all mutable domain objects. New inputs require a new calculation.

Use all four `LeaderboardTotalRankComparatorContractTest` cases here: supplied
points are eager/cached; the protected score hook remains separately callable;
virtual carried points remain comparison-time inputs; Opening ranks are lazy;
and authoritative fleets retain precedence and comparison-time reassignment.

## 3. Review ordinary LowPoint before any elimination preset

Read [AbstractLowPoint][abstract-lowpoint], [LowPoint][lowpoint], [LowPointA82Only][a82] and
[DefaultLeaderboardRankingRules][rules] together. These existing selectable schemes
now opt into composition; this affects ordinary events without selecting a new preset.
The migration is intended to preserve their existing behavior and configuration.

### Exact ordinary decision order

Each row is reached only when all preceding rows return zero:

| Order | Rule | What it consumes/decides |
|---:|---|---|
| 1 | `AUTHORITATIVE_FLEETS` | Known unequal ordered fleets decide before any potentially incomplete pair evidence is used. |
| 2 | `LATEST_MEDAL_STAGE` | Later participating Medal Series wins; ordinary participation needs a non-null score. A flagged carry can establish participation. |
| 3 | `PROVISIONAL_FLEETS` | Retained fallback for one known assignment when another differently ordered fleet exists. It is not simply a best-fleet test. |
| 4 | `PARTICIPATION` | At least one valid non-null net entry beats none; one race versus five does not itself decide. |
| 5 | `TOTAL_POINTS` | Compare accumulated **net** sums, including configured discards/factors, carries and deferred resets. |
| 6 | `MEDAL_POINTS` | Compare non-carry Medal net subtotals. These do not reset at each Series and are reached only after overall totals tie. |
| 7 | `MEDAL_BEST_SCORES` | Best-to-worst weighted scores in the prepared scoring-Medal scope, preserving existing exclusions and applicability. |
| 8 | `OVERALL_BEST_SCORES` | Best-to-worst weighted scores over all selected valid total-point entries, preserving existing exclusions. |
| 9 | `LAST_RACE` | Reverse traversal of retained overall unweighted totals, including discarded results. |
| 10 | `STABLE_DISPLAY_ORDER` | Existing sail-identifier/name fallback; it is not a sporting promotion or medal decision. |

`LowPointA82Only` omits **both rows 7 and 8**. It retains Medal subtotal comparison
and the overall last-race scope. It does not become a Medal-only tie policy.

### Follow a small ordinary example all the way through

Use a flexible leaderboard with two ordinary races, factor 1, no discards, no
carried points, and scores A `[1,4]`, B `[2,3]`. Both have participation and total 5;
no fleet/Medal criterion decides. For `LowPoint`, overall best scores compare
1 against 2, so A wins. For `LowPointA82Only`, that rule is omitted and last-race
scores 4 against 3 put B first. Reverse the comparison arguments as well.

Then introduce a discard: A `[1,6,4]`, B `[2,5,3]`, one discarded race at three
scored races. Excluding 6 and 5 leaves both at 5; LowPoint still prefers A's 1,
whereas A8.2-only prefers B's last 3. The tie rules must retain the previously
selected exclusions rather than select fresh exclusions for a filtered scope.

Finally use `perSeriesDiscardModeAndDeferredResetMatchLegacy`: trace the selected
columns, original discard pools, the pending reset, retained total/net vectors and
first decisive rule. A Qualification total of 42 followed by a resetting Finals
carry 5 and races 3,4 yields 12; a competitor still missing all later scores does
not execute that reset yet. Earlier entries remain available to the inherited
tie procedures even after their contribution to the accumulated sum is reset.

### Inspect the shared A8 operations, not just the rule names

[RaceScoreTieBreaking][ties] is used by both composition and
`AbstractScoringSchemeImpl`'s legacy callbacks. Verify its extraction against main:

- Best-score comparison starts with unweighted totals, excludes authoritative
  discards when requested and exactly-zero-factor columns, then scales once.
  Scaling preserves the scheme's “one always stays one” behavior; it is not always
  simple multiplication. Medal net scores must not be multiplied a second time.
- Ordinary last-race comparison uses unweighted totals, does not filter discards
  or zero factors, and pairs retained entries by position. Missing entries can
  therefore make the compared positions belong to different columns.
- The historical remaining-entry override survives: after paired traversal stops,
  exactly one non-exhausted iterator can override the last score decision. This is
  not an ordinary lexicographic comparison. Read the literal helper examples.
- The one-sided ordinary Medal best-score applicability check is preserved and
  documented; it is not a newly introduced symmetric rule. Attribute any proposed
  correction separately against main.
- Fractional carries and deliberate epsilon corrections remain significant. The
  inherited roundoff tolerance remains; its non-transitive edge case is documented
  and set aside by agreement, not silently normalized.

Evidence entry points: `multiMedalTiesUseTheConfiguredScopes`,
`flexibleSuppliedPointsMatchLegacyAcrossPrefixes`,
`perSeriesDiscardModeAndDeferredResetMatchLegacy`, `ScoringSchemeInteractionTest`
and `ProductionScoringReplayTest`. These include all-pair checks. A differential
test sharing the extracted helper on both sides does not independently prove that
helper correct; use main's source, literal examples and preserved production inputs.

## 4. Review callback compatibility and the extension API

`AbstractLowPoint` shares scoring behavior and retains the inherited empty policy;
the factory's concrete `LowPoint` preset opts in. Specialized formats extend the
abstract base, so inheriting point assignment does not also inherit ordinary
ranking. `AbstractLowPointFirstToWinThreeRaces` similarly shares the historical
callbacks and protected helpers; the historical, A8.2-only and Olympic concrete
presets select their own policies and preparation hooks.

Concrete presets (including `LowPointA82Only`) pass their policies to subclasses
through ordinary inheritance. A subclass changing legacy callback semantics must
extend an abstract base or override the policy/preparation method appropriately.
There are no concrete-runtime-class gates. Review
`specializedLowPointCallbacksDoNotImplicitlyOptIn` and
`concretePresetSubclassInheritsPolicyUnlessItExplicitlyOptsOut` before moving on.

The same principle applies to displayed totals: `AbstractSimpleLeaderboardImpl`
offers a protected `prepareSimpleNetPoints` hook with an empty default; standard
flexible and regatta leaderboards delegate to their scheme. A specialized
leaderboard may override that hook to preserve its own virtual total callbacks.
`PreparedNetPointsTest` checks that override as well as inherited preparation;
`PreparedWinCountsTest` checks both concrete presets and runtime subclasses.

Read `ScoringScheme`, `LeaderboardRankingPolicy`, `LeaderboardRankingPolicyContext`,
`LeaderboardRankingRule`, `LeaderboardRankingRuleContext` and `LeaderboardRankComparison`:

- Policy selection receives configuration, not a partially constructed comparator.
- The policy defensively copies its sequence. Rules may come from independent
  Open Services Gateway initiative (OSGi) bundles; there is no closed rule enum.
- The standard authoritative-fleet instance must be first because pair preparation
  may stop there. Its prepared value is named `preemptiveFleetComparisonResult`,
  exposed through `getPreemptiveFleetComparisonResult()`. This is a remaining
  ownership limitation: preparation decides that fleet ordering preempts other
  criteria, and policy validation enforces that decision rather than letting the
  scoring scheme choose its priority. Resolving this requires policy-directed
  preparation/short-circuiting; merely removing the validation would allow rules
  to consume incomplete scores. This concern remains open in the source review.
  With assertions enabled, a non-zero preemptive result now permits only its own
  getter and the two competitor-identity getters; all 17 remaining evidence getters
  reject access. The legacy decision entry point explicitly documents this check.
  If the standard display fallback is included, it must be last.
- Rule zero means “undecided”; it does not itself assign a shared sporting rank.
- Rule instances must support concurrent reuse. Calculation state belongs to the
  calculation context, not mutable fields in reusable rules or scoring schemes.
- The enum identities remain adapters for existing selectors/persistence. Arbitrary
  user-authored policy persistence and editors are future work, not delivered here.

Read all seven `ExtensibleRankingPolicyTest` cases and the separate-bundle evidence
linked by the [lock review](6218/DEPENDENT_RESULT_LOCK_REVIEW.md). The public naming
is `getLeaderboardRankingPolicy`/`createLeaderboardRankingPolicy` and
`createWinBasedLeaderboardRankingPolicy`; `RankingMetric` still means race/leg performance.

## 5. Review dependencies, performance and display integration

Only after the ordinary path, read `RankingResultDefinition`,
`CalculationLocalRankingResults` and `IndependentRankingResult`. An independent
source result retains its source population, selected columns and authoritative
discard pools; it is not merely a tie-only view of the consuming result.

Trace sporting-only sorting, tie intervals and advancement bounds on `A,(B=C),D`:
B and C both have bounds 2..3, so a cutoff at 2 is unresolved. A display name must
not manufacture the berth. Sorting assumes a lawful comparator; the numerical
limitation remains explicit in the [performance report](INDEPENDENT_RANKING_PERFORMANCE.md).

Follow the resolver's completed-map read → callback outside map operations →
put-if-absent publication → recursion-path cleanup. Competing first requests may
duplicate work, but do not wait for each other's evaluator. Use the four
`CalculationLocalRankingResultsTest` cases and the documented caller/callee lock
review, including reentrancy, failure/retry and older completion after publication.

The review must also cover `ScoringScheme.prepareWinCounts`/`prepareNetPoints`,
`FleetRaceRanking`, `AbstractLeaderboardWithCache` and `AbstractSimpleLeaderboardImpl`.
They share reviewed win/total evidence across rows or race prefixes. Inspect
`PreparedWinCountsTest`, `PreparedNetPointsTest` and `RankingPopulationWorkTest` for
fractional carries, virtual callback preservation, actual viewer data-transfer
objects and asynchronous prefix totals. Ranking order and displayed score totals
are different consumers; both need review.

Performance evidence is revision-specific. The 538-test integration campaign
predates the latest 436-test naming/demand campaign. The latest named timing
baseline is `d5c63a71d09`, not main; decisive-Final gains coexist with measured
allocation overhead and a noisy 800-competitor full-field slowdown. Earlier
main-versus-branch measurements, including the tie-heavy CPU/allocation increases,
remain in `/home/uhl/data/SAP/sailing/research/bug6218/ci-and-performance-20261220/PERFORMANCE_RESULT.md`.
None of these diagnostic timings establishes deployment-performance acceptance.

Existing eager score preparation and the earlier-finisher penalty/suppression scan
are **not main regressions**. Their separate P3 issues #6385 and #6384 are deferred
until after Fortaleza; materialized older-race scores reduce tracked-fallback exposure.

## 6. Then review historical changes and each new preset

1. Review the existing historical composed policies and retained callback bridges:
   `EliminationLeaderboardRankingRules`, `DirectQualificationPromotions`,
   `WinCountRanking`, `WinBasedStageRanking`, `ReverseRaceColumnComparison` and
   `HeatStageRanking`, plus their first-to-two/three and promotion scheme callers.
   Further migration described in [the historical plan](HISTORICAL_ELIMINATION_MIGRATION.md)
   is deferred. Distinguish the two deliberate iterator/preceding-stage repairs from
   behavior-preserving extraction; read their dedicated regressions and historical replays.
2. Review [Olympic specification](6218/SPECIFICATION.md) →
   `FormulaKite2026TieSpecificationTest` → `LowPoint2026OlympicKiteAndIQFoil` and
   its stage/promotion/first-to-target helpers. Include `LazyQualificationRankingTest`
   and the `LadderEvidence` documentation. Reconcile the latest Fortaleza draft's
   fallback wording before event acceptance.
3. Review [reduced-points dinghy rules](REDUCED_POINTS_DINGHY.md) →
   `ReducedPointsDinghyScoringTest` → `LowPointReducedPointsDinghy`/
   `ReducedPointsFinalsRankingRule`. Keep Qualification and Finals policy selection
   independent and check the literal three-way discriminator and complete Kiel replays.
4. Review [Sailing Champions League 2022](SCL_2022.md) →
   `SailingChampionsLeague2022ScoringTest` → `LowPointSailingChampionsLeague2022`/
   `FirstToWinPointsStageRankingRule`. Its carry-inclusive points total and target-
   dependent tie policy differ from the Olympic win total and first-target truncation.
5. Review `ScoringSchemeType`, `DomainFactoryImpl`, `ScoringSchemeTypeFormatter`,
   English/German messages, fixture-loader changes and `RankingMetric` documentation.
   Check every remaining path in the whole-branch diff, including review/test resources
   and `AGENTS.md`, rather than treating this narrative as an exhaustive file manifest.

## 7. Record findings and finish the integration review

For each section, record **contract → input → expected/actual → affected path →
introduced or inherited → disposition**. Leave it unreviewed until actually examined.
Tests are evidence, not a substitute for Axel's source review or event-rule approval.

The [entry README](6218/README.md#remaining-review-and-delivery-work) lists remaining
sporting, incomplete-event replay, browser/admin, replication, CI and deployment work.
Kiel's completed final-view replay does not reconstruct historical correction states.
The agreed delivery remains review → main merge → downstream release → paired
Kiel/Vilamoura ARCHIVE migrations and candidate verification; Tutzing's carry setting
is already applied. The accepted equal-score per-race ordering variation is not a blocker.

[comparator]: ../../java/com.sap.sailing.domain/src/com/sap/sailing/domain/leaderboard/impl/LeaderboardTotalRankComparator.java
[factory]: ../../java/com.sap.sailing.domain/src/com/sap/sailing/domain/leaderboard/impl/LeaderboardTotalRankCalculation.java
[preparation]: ../../java/com.sap.sailing.domain/src/com/sap/sailing/domain/leaderboard/impl/AbstractLeaderboardTotalRankCalculation.java
[comparison]: ../../java/com.sap.sailing.domain/src/com/sap/sailing/domain/leaderboard/impl/LeaderboardRankComparisonImpl.java
[comparison-api]: ../../java/com.sap.sailing.domain/src/com/sap/sailing/domain/leaderboard/LeaderboardRankComparison.java
[legacy]: ../../java/com.sap.sailing.domain/src/com/sap/sailing/domain/leaderboard/impl/LegacyLeaderboardTotalRankCalculation.java
[composed]: ../../java/com.sap.sailing.domain/src/com/sap/sailing/domain/leaderboard/impl/ComposedLeaderboardTotalRankCalculation.java
[lowpoint]: ../../java/com.sap.sailing.domain/src/com/sap/sailing/domain/leaderboard/impl/LowPoint.java
[abstract-lowpoint]: ../../java/com.sap.sailing.domain/src/com/sap/sailing/domain/leaderboard/impl/AbstractLowPoint.java
[a82]: ../../java/com.sap.sailing.domain/src/com/sap/sailing/domain/leaderboard/impl/LowPointA82Only.java
[rules]: ../../java/com.sap.sailing.domain/src/com/sap/sailing/domain/leaderboard/impl/DefaultLeaderboardRankingRules.java
[ties]: ../../java/com.sap.sailing.domain/src/com/sap/sailing/domain/leaderboard/impl/RaceScoreTieBreaking.java
