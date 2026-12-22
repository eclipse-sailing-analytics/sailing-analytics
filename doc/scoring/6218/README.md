# #6218: Formula Kite/iQFOiL scoring proposal

Implementation and test proposal, 19 December 2026, based on the extensible
ranking-policy refactor on `bug5788` and issue
[#6218](https://github.com/eclipse-sailing-analytics/sailing-analytics/issues/6218).
Production implementation was subsequently authorized. The
[composed-preset checkpoint](IMPLEMENTATION_CHECKPOINT.md) records the original
318 passing regressions and the 21 December follow-up: **38 passing specification
cases**, including four evolving Quarterfinal/Semifinal cases and 1,956 normal
terminal Final histories. It also records shared legacy components and remaining
sporting/integration questions. The earlier [tests-first result](TIE_TEST_CHECKPOINT.md)
is retained as historical evidence.

## Continue the review here — 21 December update

**Confirmed delivery direction:** review the existing `bug5788` branch for main,
with Fortaleza as the priority. Include completed LowPoint/LowPointA82Only
migrations, shared runtime/helpers and the two bug fixes described below, the new
Kite/iQFOiL and reduced-points dinghy presets, and SCL 2022. Finish independent-result
performance work while preserving fractional/epsilon corrections. Defer only further historical
Kite/iQFOiL migration; a replacement delivery branch is unnecessary. The agreed
Kiel/Vilamoura ARCHIVE rollout remains part of delivery after review, merge and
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
All 538 focused tests pass and Eclipse reports zero errors/warnings. The
integration is on `bug5788`. The older tracked-score penalty-adjustment scan remains
quadratic; the performance report distinguishes that remaining whole-pipeline
cost from the completed independent-result/helper integration.
The earlier green CI at `7d726e097ea` predates this integration; obtain exact-head
CI after publication before merge.

**Naming clarification:** the new runtime types are `LeaderboardRankingPolicy`,
`LeaderboardRankingPolicyContext` and `LeaderboardRankingRuleContext`. They order
leaderboard results, including selected Qualification/intermediate stages.
`RankingMetric` retains its name and now explains race/leg performance ordering
versus leaderboard scoring/ranking in its Javadoc. This is a naming/documentation
change, with scoring behavior preserved. The separate historical carry concern
is tracked as P3 [#6383](https://github.com/eclipse-sailing-analytics/sailing-analytics/issues/6383).

The reduced-points dinghy addition has **204 passing cases**, with **400 passing
tests overall** in the latest focused campaign and zero Eclipse errors/warnings.
This includes all six runtime Qualification/Finals combinations. The three
selectable factory presets use full-A8 Qualification; A8.2-only Qualification
is an explicit runtime extension, awaiting persisted selection when needed.

Suggested next reading order:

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
5. Review enum/factory/English-German selector integration, then the paired Kiel
   scheme/offset migration beside Vilamoura in the durable ARCHIVE rollout plan.

Whole-branch review route and raw evidence:
`/home/uhl/data/SAP/sailing/research/bug6218/review-20261221/README.md` and
`dinghy-presets-20261221/README.md` in the same research root. Earlier green CI
is revision-specific; obtain CI for the new pushed revision before merge.

## Documents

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
