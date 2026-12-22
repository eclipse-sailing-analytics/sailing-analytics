# bug5788 review: shared ranking and Olympic 2026 scoring

**Review entry point, updated 22 December 2026.** Start here for the whole
`bug5788` branch, including [#6218](https://github.com/eclipse-sailing-analytics/sailing-analytics/issues/6218),
the reduced-points dinghy presets and Sailing Champions League 2022. Production
implementation is authorized; close review, merge and deployment remain ahead.
The [implementation checkpoint](IMPLEMENTATION_CHECKPOINT.md) distinguishes the
latest verification from the retained original proposal and tests-first evidence.

## Start here: the whole #5788 refactoring is still to be reviewed

The shared refactoring and ordinary LowPoint migration still await full review.
Start by building an overall understanding; the guide assumes no prior familiarity
with this refactoring. Despite this file's historical `6218/` location, it is the
entry point for the whole branch.

**First read [the detailed #5788 and LowPoint walkthrough](../REFACTORING_REVIEW.md).**
It first explains the separation of score preparation, policy and rule execution.
Then it compares main with the extracted calculation, explains constructor and pair
preparation, then walks through every ordinary LowPoint/LowPointA82Only criterion,
examples, retained edge cases, callback compatibility, public APIs and tests. Only
after that does it move to dependencies, historical changes and the new presets.
Use its pinned whole-branch diff commands; reviewing only the latest commit would
miss most of #5788. The dated progress below reports implementation/test evidence,
not completion of your source review.

## Continue the review here — 22 December update

**Confirmed delivery direction:** review the existing `bug5788` branch for main,
with Fortaleza as the priority. Include completed LowPoint/LowPointA82Only
migrations, shared runtime/helpers and the two bug fixes described below, the new
Kite/iQFOiL and reduced-points dinghy presets, and SCL 2022. Retain the completed
independent-result/helper optimization and demand-driven Qualification ranking,
preserving fractional carries and intentional epsilon corrections. Further historical
Kite/iQFOiL migration and the P3 optimizations below are deferred until after Fortaleza.
The agreed Kiel/Vilamoura ARCHIVE rollout remains part of delivery after review, merge and
downstream release, with complete replay and applicable Qualification policies.
Floating-point divergence is set aside at Axel's request.

The two completed bug fixes are:

- **First-to-two last-Medal-race tie-break** (`fc2c9efab70`): an iterator positioned
  at the end was passed to a forward filter, silently skipping that criterion.
  It now walks backward to find the last scored Medal race. The historical audit
  found placing changes for Vilamoura 2022 and Tutzing 2020, requiring the agreed
  event-specific preset/carry settings. Tutzing's setting is already applied;
  Vilamoura's preset migration remains part of the ARCHIVE rollout.
- **Historical iQFOiL preceding-stage fallback** (`ed9d3837c7a`): the code read the
  first competitor's scores twice instead of inspecting both competitors. It now
  recognizes Medal participation by the second competitor when choosing the
  preceding-stage comparison. The regression demonstrates a public-callback
  defect; it does not establish a historical complete-leaderboard placing change.

**Performance integration, 22 December:** production code now uses sorted sporting
tie intervals instead of the quadratic matrix, with calculation-local fleet wins,
Final evidence and historical heat positions. Viewer and race-prefix totals reuse
request-local win evidence while retaining fractional carries. See
[the implementation, verification and measurements](../INDEPENDENT_RANKING_PERFORMANCE.md).
The published `d5c63a71d09` integration passed 538 focused tests with zero Eclipse
errors/warnings. The replaced matrix was introduced on this branch, not inherited
from main; its before/after gains must not be presented as gains over main.

**Qualification-demand follow-up, 22 December:** this revision on top of
`d5c63a71d09` separates stage activation/assignments from lazy entitlement inference.
Known finalists with decisive Final criteria no longer compute Qualification
**ranking**; missing membership, actual fallback and full-field classification can
still require it. Qualification **score reads and discard preparation remain eager,
as on main**. Getter and factory naming now consistently uses `LeaderboardRankingPolicy`, and `LadderEvidence`
documents the dependency/lifetime rules. The follow-up passes **436 tests**, with
zero Eclipse errors/warnings and clean Javadoc/doclint. Its measured production
sources/binaries match the final verification snapshot. Named-baseline measurements
and remaining eager-preparation costs are in the performance report linked above.
Against `d5c63a71d09`, decisive-Final CPU medians fell about 50%/44% at 200/800
competitors; the 800-competitor full-field median rose 3.1%, and tied/full-field
allocation rose 0.4–1.6%. Substantial inter-JVM variation limits timing conclusions.

**Imported Kiel baseline:** after authenticated access and a user-approved local
server restart, all 337 available competitors' overall ranks/totals and 3,119 score
cells agree with a fresh public reference. Authoritative regatta configuration also
matches. Per-race displayed-rank differences expose an existing reproducibility gap:
the same per-race ordering implementation as main lacks a deterministic fallback for
equal scores, and REST enumerates that list. Axel accepts this existing equal-score
ordering variation; it is not an active repair requirement or review blocker. A
master-data export is preserved in the durable
`lazy-qualification-20261222/kiel-local/` evidence directory. Complete
offline baseline/migration replays pass with competitors registered in snapshot
order and reverse order; direct Finals A8 plus the two identified offset removals
preserves all 142 Skiff overall placings. These are 16 executions, including two
empty Mixed Dinghy checks, with 10,138 cell checks and 38,756 unordered pairs checked
in both directions. Reconstructed incomplete-event views remain outstanding:
Qualification only, carry only, first Final, and partial second Final. They will
use the latest saved corrections, not authentic historical live snapshots.

**Naming clarification:** the new runtime types are `LeaderboardRankingPolicy`,
`LeaderboardRankingPolicyContext` and `LeaderboardRankingRuleContext`. They order
leaderboard results, including selected Qualification/intermediate stages.
`RankingMetric` retains its name and now explains race/leg performance ordering
versus leaderboard scoring/ranking in its Javadoc. This is a naming/documentation
change, with scoring behavior preserved. The separate historical carry concern
is tracked as P3 [#6383](https://github.com/eclipse-sailing-analytics/sailing-analytics/issues/6383).

The reduced-points dinghy addition has **204 passing cases**, included in the
latest 436-test campaign. This includes all six runtime Qualification/Finals combinations. The three
selectable factory presets use full-A8 Qualification; A8.2-only Qualification
is an explicit runtime extension, awaiting persisted selection when needed.

### Deferred or accepted items

- **P3, after Fortaleza:** [#6384](https://github.com/eclipse-sailing-analytics/sailing-analytics/issues/6384)
  shares penalty/suppression-adjusted tracked ranks in one pass;
  [#6385](https://github.com/eclipse-sailing-analytics/sailing-analytics/issues/6385)
  defers unnecessary earlier-series scores/discards. Both address inherited main
  behavior, not regressions or prerequisites for #5788/#6218. Older races normally
  have imported or Race Manager App-entered scores, reducing tracked-fallback exposure.
- Historical carry-column concern [#6383](https://github.com/eclipse-sailing-analytics/sailing-analytics/issues/6383)
  remains separate P3 investigation without demonstrated production impact.
- Equal-score per-race ordering variation is accepted existing behavior. Further
  historical Kite/iQFOiL migration and roundoff-scale divergence remain deferred.

### Remaining review and delivery work

- Resolve the authoritative Fortaleza dinghy tie sequence and the latest draft's
  previous-common-stage Kite/iQFOiL fallback versus the implemented Qualification fallback.
- Finish whole-branch code review, class-specific Kiel Qualification applicability
  and reconstructed incomplete-event replays.
- Complete browser/admin, replication/mixed-version and deployment-performance
  acceptance. Local restart/import and offline final-view replays are already checked.
- Obtain **exact-head continuous integration (CI)** before merge. The successful
  `7d726e097ea` CI predates these changes; the `d5c63a71d09`
  [Actions run](https://github.com/eclipse-sailing-analytics/sailing-analytics/actions/runs/51067776419)
  was still running at the 22 December pre-publication check. Jenkins API access
  returned HTTP 403. Neither establishes CI for this follow-up.
- Then follow review → main merge → downstream release → paired Kiel/Vilamoura
  ARCHIVE migrations and candidate verification. Tutzing's carry flag is already
  applied and verified. The new preset migrations remain pending.

### Suggested reading order from scratch

1. Review the shared foundation: `LeaderboardTotalRankComparator`,
   `AbstractLeaderboardTotalRankCalculation`, its legacy/composed adapters,
   `LowPoint.getLeaderboardRankingPolicy`, `DefaultLeaderboardRankingRules` and
   `RaceScoreTieBreaking`. Use `LeaderboardTotalRankComparatorContractTest` and
   `LowPointRankingCompositionTest` to trace score/discard and callback contracts.
2. Review the public policy/context API, `IndependentRankingResult`,
   `CalculationLocalRankingResults` and their extension/performance/concurrency tests.
   Read the [performance report](../INDEPENDENT_RANKING_PERFORMANCE.md) and
   [dependency/lock review](DEPENDENT_RESULT_LOCK_REVIEW.md).
3. Read [Specification §6](SPECIFICATION.md#6-21-december-draft-and-dinghy-review-addendum)
   for unresolved event-rule differences, then the Olympic specification/tests and
   `LowPoint2026OlympicKiteAndIQFoil`. Follow `EliminationStageRankingRule`, its
   `LadderEvidence` Javadoc and `LazyQualificationRankingTest` for demand boundaries.
4. Continue with the dinghy and historical/preset review below.

For the dinghy addition:

1. [Specification §6](SPECIFICATION.md#6-21-december-draft-and-dinghy-review-addendum):
   Fortaleza draft differences, the three dinghy policies and independent
   Qualification choice. The event's authoritative policy is still pending.
2. [Dinghy setup and examples](../REDUCED_POINTS_DINGHY.md), then
   `ReducedPointsDinghyScoringTest` and its literal three-way/Kiel examples.
3. `LowPointReducedPointsDinghy`, `ReducedPointsFinalsRankingRule`, then
   `IndependentRankingResult`'s rank-bound example, comparator constructor,
   `QualificationTiePolicy` and explicit-policy factory overload.
   Check complete-leaderboard carry binding, lazy source results, all six policy
   combinations, original discard pools, live activation and selected prefixes.
4. [Latest implementation checkpoint](IMPLEMENTATION_CHECKPOINT.md) and
   [test matrix addendum](TEST_MATRIX.md#g-reduced-points-dinghy-review-addendum).
   Review the recent conditional-local changes with the
   [resolver lock review](DEPENDENT_RESULT_LOCK_REVIEW.md).
5. Review [Sailing Champions League 2022](../SCL_2022.md), the two historical repairs
   above, and the retained historical callback bridges. Then review enum/factory/
   English-German selector integration and the paired Kiel scheme/offset migration
   beside Vilamoura in the durable ARCHIVE rollout plan.

Whole-branch review route and raw evidence:
`/home/uhl/data/SAP/sailing/research/bug6218/review-20261221/README.md` and
`lazy-qualification-20261222/README.md` in the same research root. Earlier green CI
is revision-specific; obtain CI for the new pushed revision before merge.

## Documents

- [Whole-branch refactoring and LowPoint review](../REFACTORING_REVIEW.md): the
  first reading, with old/new paths, exact ordinary rule order, examples and source links.
- [Independent ranking performance](../INDEPENDENT_RANKING_PERFORMANCE.md):
  integrated sorted results, helper/display preparation and before/after evidence;
  the numerical-divergence follow-up is deferred.
- [Further historical elimination migration](../HISTORICAL_ELIMINATION_MIGRATION.md):
  proposed next steps for old iQFOiL and two-heat Kite, existing composition,
  preceding-stage/heat dependencies and unchanged-output verification.
- [Reduced-points dinghy presets](../REDUCED_POINTS_DINGHY.md): three Finals
  policies, independent Qualification selection, live-score contract and Kiel
  repair examples; Fortaleza's dinghy choice remains pending.
- [Implementation checkpoint](IMPLEMENTATION_CHECKPOINT.md): setup, components,
  verification and remaining work; [dependent-result lock review](DEPENDENT_RESULT_LOCK_REVIEW.md).
- [Sporting specification](SPECIFICATION.md): source clauses, ties, progression,
  result validity and remaining interpretations.
- [Implementation design](IMPLEMENTATION.md): reusable ranking components,
  independent Qualification evidence and integration with the existing model.
- [Test matrix](TEST_MATRIX.md): 103 named Olympic cases plus the dinghy addendum,
  including executable live-stage
  protection cases P16/P17, complete leaderboard examples,
  16 ordinary terminal winner sequences and 1,956 full Final finishing histories.
- [Example validation](VALIDATION.md): independent arithmetic checks. Run
  `python3 validate-proposal-examples.py`; output is `example-validation.json`.
- [Executable tie-test checkpoint](TIE_TEST_CHECKPOINT.md): requested nested
  Qualification ties, Final ties and non-sailed Final; exact gaps and test results.

## Latest user decisions

- SwissTiming confirms, as reported by Axel on 21 December 2026, that **RRS B8
  is deleted at least for this Olympic cycle**. Ordinary A8 for windsurfing
  Qualification is therefore confirmed for this format. Future Series/Regatta
  selection of a tie policy within a general scoring scheme remains a #5788
  configuration goal; it is not an implemented setting in this preset.
- Final race columns display ordinary rank/score, as in historical Kite; only
  contributions to the Final total are mapped to wins. Leg columns display race
  ranks, and the manual earned-win carry column displays its credits.
- Qualification discards use ordinary authoritative configuration, preserving
  separate Preliminary/Elimination pools. Cross-Series discard brackets and a
  Marathon exclusion cap remain the existing follow-up concern.
- Promotion counts remain hard-coded: Qualification 6–10 to Quarterfinal;
  3–5 plus Quarterfinal top two to Semifinal; 1–2 plus Semifinal top two to Final.
- Shared, parameterized promotion/classification components should eventually
  serve old iQFOiL, old two-heat Kite and the new format, including incomplete
  events. Stage scoring and format-specific tie/fallback policies stay explicit.
- Retain the **manually entered** earned-win carry column, ordinarily 1,1,0,0 for
  the four finalists. No automatic carry award is required.
- Live standings assume the regatta will complete. Semifinal fallback after an
  aborted Final is the working sporting assumption; prefer removing/invalidating
  Final results through existing model operations. Residual carry/assignments
  must not keep the invalidated Final active.
- During live Quarterfinal racing, q1–q5 stay ahead of its participants; during
  live Semifinal racing, q1/q2 stay ahead. Missing individual stage scores do not
  remove sporting entitlements. Manual and mocked tracked-score regressions now
  cover changing leaders, score loss and re-entry with full-field/pairwise checks.
- Editable Series promotion properties and a new event-closure mechanism are
  not prerequisites for this first preset implementation.
- Fortaleza is the intended event/deployment context. No special Fortaleza
  variation was established from the original Olympic-format PDF. The newly
  supplied Sailing Instructions draft now raises different dinghy ties and
  previous-common-stage windsurfing/kite fallbacks; see specification §6.

## Source provenance

Requested specification:
<https://github.com/user-attachments/files/34682390/2.SAL_05_Competition_Format.pdf>.
The issue's other attachment, `34574713`, is byte-identical. PDF footer:
*IOC – World Sailing – ORIS: Sailing, Competition Format, Release 9 Version 0 –
25 Aug 2026*. Size 1,252,198 bytes; SHA-256:

```
b988e755ed15ca9c9f6d8938000e1a0105434bcc1a185283a73d7a41035bc024
```

Rendered pages 3–4 were inspected: green additions are retained and red text is
deleted. This matters for discard thresholds 5/10, promotion ranges, Final
rank-based ties and incomplete-stage classification. The PDF is an Olympic-format
draft; remaining interpretations are explicitly marked in the specification.

Appendix A8 reference: World Sailing
[2025–2028 Racing Rules of Sailing with Changes and Corrections](https://media.sailing.org/sailing/wp-content/uploads/2025/07/29083752/2025-2028-RRS-with-Changes-and-Corrections.pdf),
printed p. 61. Retained PDF SHA-256:
`4d37c61a65d6b7a67b1b59ada489d87cdf9edf3f90fa5aa70b7e19d0e5f79d10`.

Examined source baseline:
`6aa925264c9957cfe4a6334b2521de6880f04c0d`, merging `eclipse-main` into
`bug5788`, including ranking-policy commit
`a65b1b7bf8ecb843df5dd9bf8fb9481042025f9e`.

Raw PDFs, rendered pages, issue captures and pinned-source hashes are preserved
in the durable research archive:
`/home/uhl/data/SAP/sailing/research/bug6218/fortaleza-proposal-20261219/`.
These committed documents are the reviewable proposal checkpoint; retain the
archive's handoff and raw evidence when revising them.
