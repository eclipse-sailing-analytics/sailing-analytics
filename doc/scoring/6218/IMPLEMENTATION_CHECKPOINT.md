# Composed #6218 preset — 19 December 2026

Axel subsequently authorized production implementation. The tests-first stopping
point is superseded. The new preset is
`LOW_POINT_2026_OLYMPIC_KITE_AND_IQFOIL`; the specification factory now selects it.

## Latest checkpoint: 22 December Qualification demand and review restart

The latest follow-up completes `getLeaderboardRankingPolicy`/factory naming and
documents `LadderEvidence`. Known finalists with decisive Final results avoid
Qualification ranking; missing membership, prescribed fallback and complete-field
classification still demand it. Score/discard preparation remains eager as on main.
The earlier sorted-result/helper integration is published as `d5c63a71d09`.

Final frozen verification: **436 tests in 14 classes, zero failures/skips**,
zero Eclipse errors/warnings and clean Javadoc/doclint. This includes the 204 dinghy,
38 Olympic and six demand-boundary cases. All 921 captured source hashes match the
pre-publication workspace; measured production binaries match final verification.
The earlier 538-test integration and 400-test dinghy campaigns below are separate,
revision-specific results, not additional tests run on this follow-up.

Complete Kiel corrected-score replays now pass for six baseline leaderboards and
two Skiff migrations, each in snapshot and reverse competitor registration order.
Both Skiff migrations preserve all 142 overall placings after only the two confirmed
offset removals. Reconstructed incomplete-event views and class-specific policy
applicability remain open. The local server restart/import baseline also passes;
browser/admin, replication/mixed-version and deployment acceptance remain open.

Start the whole-branch review at [README.md](README.md). It records accepted per-race
tie ordering, deferred P3 issues #6383/#6384/#6385 and exact-head CI requirements.
See [performance evidence](../INDEPENDENT_RANKING_PERFORMANCE.md) for the named
intermediate-branch baseline, decisive-Final gains, full-field/allocation overhead
and timing limits; [lock review](DEPENDENT_RESULT_LOCK_REVIEW.md) for the final
acyclic dependency graph. Durable evidence: `lazy-qualification-20261222/` under
`/home/uhl/data/SAP/sailing/research/bug6218/`.

## 21 December checkpoint: dinghy alternatives and independent Qualification

The follow-up adds three `LOW_POINT_REDUCED_POINTS_DINGHY_*` identities with
one shared scheme and one Finals rule. Read
[the setup/contract](../REDUCED_POINTS_DINGHY.md) and
[specification §6](SPECIFICATION.md#6-21-december-draft-and-dinghy-review-addendum)
before reviewing `LowPointReducedPointsDinghy`, `ReducedPointsFinalsRankingRule`
and `ReducedPointsDinghyScoringTest`. Enum, factory and English/German selector
integration are included. Carries stay manually entered; ordinary points display,
original Qualification discard pools and partial live finalist protection apply.

`IndependentRankingResult` now accepts an explicit source `LeaderboardRankingPolicy`, with
`QualificationTiePolicy.A8` and `A82_ONLY` standard compositions. Its existing
overload, the Olympic/SCL presets and all three new dinghy factory identities
still select full A8. The dinghy runtime extension supports all six combinations;
persisted Series/Regatta policy selection remains future work.

At that checkpoint, assertion-enabled verification: **400 passed, zero failures/errors/skips**:
204 dinghy, 24 ordinary composition, 40 SCL, 38 Olympic, 34 scheme interaction,
39 production replay, four historical first-to-two, four dependent-result,
two elimination fallback, seven public extension and four comparator-contract
cases. Eclipse workspace: **zero errors and warnings**. Per-class XML and exact
commands are in durable research
`dinghy-presets-20261221/verification-20261221T160641Z/`; its 400-test result
supersedes inconsistent shared-launcher counts and a timed-out combined run.

Axel's `final` conditional-assignment correction is applied across recent
presets/shared rules and recorded in `AGENTS.md`. The resolver's control flow
retains the same publication/callback order; its updated
[lock review](DEPENDENT_RESULT_LOCK_REVIEW.md) and all four resolver regressions
cover competing publication, recursive dependencies and failure cleanup.

The review route includes Kiel's direct-A8/offset migration beside Vilamoura.
The 22 December checkpoint above supersedes this checkpoint's then-open complete
Kiel replay and local restart work. Sporting clarification and remaining integration
acceptance are still required; passing local tests do not establish exact-head CI.

## 21 December live Quarterfinal/Semifinal review follow-up

The review identified a gap between complete stage snapshots and evolving live
scores. Four new cases in `FormulaKite2026TieSpecificationTest` close that gap:

| Factory | Source variants | Protected competitors |
|---|---|---|
| `liveQuarterfinalProtectsDirectEntrantsAsProvisionalScoresChange` | Manual scores; mocked live tracked ranks | q1–q5 above all Quarterfinal participants |
| `liveSemifinalProtectsDirectFinalistsAsProvisionalScoresChange` | Manual scores; mocked live tracked ranks | q1/q2 above all Semifinalists; both Quarterfinal advancers above its non-advancers even without individual Semifinal scores |

Each variant checks registration alone, one/two/three available provisional
scores with changing leaders, a complete provisional ranking, loss of all scores,
and re-entry: **28 full-field snapshots**, each with all 20 positions and all
400 ordered comparator pairs. The input checks verify missing cells remain null
and carry no fabricated penalty. Mocked races explicitly report live racing,
have started, and have neither finishing nor finished times. No Final assignments
or carries are needed to protect direct finalists.

The complete specification class passes **38/38**, including the original 34
cases and all 1,956 terminal Final histories. Eclipse's incremental workspace
build reports **zero errors and zero warnings**, including the test project.
Only tests and documentation changed; production ranking already satisfies these
expectations. This is scoring-boundary coverage, not GPS/browser integration or
automatic insufficient-finisher abandonment. See P16/P17 in the
[103-case matrix](TEST_MATRIX.md); P08 now explicitly distinguishes the
race-management prerequisite from a partially scored live race.

Reproduction: JUnit 5, class `com.sap.sailing.domain.test.FormulaKite2026TieSpecificationTest`
in project `com.sap.sailing.domain.test`, with `-ea`; the saved
`com.sap.sailing.domain.test - com.sap.sailing.domain.test.ScoringSchemeInteractionTest`
launcher supplies the assertion-enabled settings. Evidence:
`/home/uhl/data/SAP/sailing/research/bug6218/review-20261221/live-stage-tests/`.
Earlier 19/20 December counts below remain revision-specific historical results.

### Subsequent B8 clarification

Axel reports SwissTiming's confirmation on 21 December that **RRS B8 is deleted
at least for this Olympic cycle**. This resolves Jakub Lank's draft comment and
confirms the implemented ordinary A8 Qualification tie procedure for both
disciplines. The clarification is recorded in specification S13 and matrix Q19;
the code and executable expectations already agree. Selectable Series/Regatta
tie policies within a general scoring scheme remain future #5788 configuration
work, including persistence, editor and replication support.

## Components and compatibility

- `RankingResultDefinition` and the calculation-local resolver publish completed,
  read-only dependent evidence. Cycles fail explicitly; competing first requests
  may calculate independently, with no wait for unfinished evaluators. The public
  context method is default-compatible with external implementations. See the
  [lock review](DEPENDENT_RESULT_LOCK_REVIEW.md).
- `IndependentRankingResult` evaluates Qualification over the original population,
  selected columns and authoritative discard pools. It excludes display ordering
  and exposes best/worst rank bounds for unresolved sporting cutoffs.
- `DirectQualificationPromotions` shares stage protection decisions with historical
  iQFOiL and Kite. `StagePromotionConnection` and `EliminationStageRankingRule`
  compose direct entrants with source-stage advancers. Event-wide stage activation
  prevents pair-dependent treatment of missing individual live results. A carry
  or future assignment alone cannot activate the new format's Final.
- `WinCountRanking`, `ReverseRaceColumnComparison` and `WinBasedStageRanking`
  implement independent win, chronological tie and fallback operations.
  `FirstToWinRaceScope` stops the new Final's contributing sequence after the
  first two-win race. `HeatStageRanking` preserves old Kite's independently ranked
  heats and subsequent interleaving.
- Historical policies preserve their participation, target gate, carry treatment,
  sequential heat positions, lazy Opening result and recursive preceding-stage
  callbacks. Their behavior is deliberately different from the new format's
  direct Qualification fallback. Unreviewed subclasses retain callback selection.
  At the original 19 December checkpoint the first-to-two last-Medal iterator
  behavior was retained. This was superseded by `fc2c9efab70` on 20 December:
  backward traversal now restores the skipped tie criterion. The historical
  impact audit and event-specific remedies are summarized in the
   [review entry point](README.md#continue-the-review-here--22-december-update).
- The new preset uses the existing public policy executor and shared components.
  Its enum entry is an adapter for existing selection/persistence APIs, not a new
  closed ranking-rule catalogue. The existing 28 enum entries and localized names
  and descriptions are unchanged.

## Binding and operator setup

1. Select **Formula Kite / iQFOiL 2026** in the existing Administration Console
   scheme selector. English and German names and descriptions are supplied.
2. Keep Qualification in one or more non-Medal Series. Configure its ordinary
   discard thresholds explicitly; the draft's example is `[5,10]`. Separate
   Preliminary/Elimination pools retain their own rules. This does not resolve
   the separate Marathon cross-Series exclusion-cap problem.
3. Create three Medal Series in sporting order: Quarterfinal, Semifinal, Final.
   Each starts with zero score and has an **explicit empty discard rule**. The
   first two each contain one race. Only Final starts with a non-discardable
   earned-win carry column, followed by its races. Elimination factors must be 1.
   Contradictory settings are reported rather than silently overwritten.
4. Assign Qualification 6–10 to Quarterfinal; 3–5 and its two advancers to
   Semifinal; 1–2 and the Semifinal's two advancers to Final. Assignments remain
   operator inputs. Enter Final carry values manually, ordinarily `1,1,0,0`.
5. A real flexible leaderboard binds its first two Medal columns to Quarterfinal
   and Semifinal, its third to manual Final carry, and later Medal columns to
   Final races. Non-Medal columns form Qualification. Its stage resets are supplied
   by that fixed recipe because flexible columns have no Series reset/carry flags.

Names may be translated or changed: binding uses Series/column order and identity,
not labels. The new format's Final compares all win totals, including provisional
totals below two, then reverse Final race ranks excluding carry, then Qualification.
Later entered race results cannot replace the first-to-two outcome or its medal
tie evidence. Correcting that outcome rebuilds the valid prefix.

Following Axel's 20 December decision, viewer race cells retain ordinary rank/score,
as in historical Kite. Only contributions to the Final total map those scores to
wins through `getNetPointsForScoreSum`. The proposed `getNetPointsForDisplay` hook
has been removed; DTO cells again copy `entry.getNetPoints()` directly. Carry
values remain earned wins; leg details retain their existing race-rank path.
Uncorrected points are still filled only when explicitly requested.

The correction editor was traced separately: `EditableLeaderboardPanel` replaces
viewer race cells with `TotalPointsEditCellProvider`, which renders and edits
`totalPoints`. Its correction/penalty callbacks retain their effective total/net-point
triples, and viewer cells use the ordinary net-score representation. This review
does not claim browser end-to-end coverage. Actual DTO assertions cover ten
ordinary Quarterfinal/Semifinal cells, four Final score cells, their carries,
win-based overall totals and absent unrequested uncorrected values. A fourth-place
Final cell shows 4 while a carried win alone yields an overall total of 1.
Leg-rank preservation has a tracked-rank
assertion and source-path review, not an actual leg-detail DTO fixture.

For the working aborted-Final interpretation, unlink **all** Final tracked races,
remove absolute and incremental Final score corrections, and clear Final penalty
reasons. Leaving another source intact can reveal its score. The regression does
these operations, retains carries/assignments, checks Semifinal fallback, then
re-enters a Final result. A race-log status change alone is not asserted to remove
manually corrected results. Existing historical time semantics remain unchanged:
a race prefix is not a persisted audit of earlier correction revisions.

## 20 December display correction and CI follow-up

The revised score-cell/win-total display passes all **34 specification tests**,
including the 1,956 enumerated Final histories and the actual viewer DTO assertion.
The seven historical Kite tests and three DTO-cache invalidation tests also pass.
Affected domain, domain-common, domain-test and GWT UI projects remain free of
errors and warnings; the unrelated whole-workspace counts below still apply.

The first full CI run of the published 19 December checkpoint failed: four
dependent-result tests accessed a package-private class across OSGi bundles, and
four unrelated GitHub-release tests received HTTP 403 on their first API page.
The resolver tests now use the public context API. Real separate Equinox bundles
reproduce all four original access errors and pass all four replacements; the
plain launcher also passes 4/4. The production resolver remains private.
This local repair does not establish green full CI or resolve the GitHub API errors.

Evidence and revised benchmark provenance:
`/home/uhl/data/SAP/sailing/research/bug6218/ci-and-performance-20261220/`.

## Original 19 December verification

All runs use the assertion-enabled Eclipse launcher and are serialized to avoid
the previously observed concurrent JUnit-result contamination.

| Suite | Passed | Existing skips |
|---|---:|---:|
| Formula Kite 2026 specification | 34 | 0 |
| Composed/callback differential | 24 | 0 |
| Scheme interactions | 34 | 0 |
| Offline production replays | 38 | 0 |
| Historical three-win Kite | 7 | 0 |
| Historical iQFOiL promotions | 7 | 0 |
| Leaderboard scoring/ranking | 67 | 0 |
| LowPoint scoring/ranking | 13 | 0 |
| Elimination scoring/ranking | 68 | 0 |
| Untracked score corrections | 1 | 0 |
| Comparator contracts | 4 | 0 |
| DTO cache invalidation | 3 | 0 |
| Race-column cache | 1 | 0 |
| Score scaling | 6 | 0 |
| External ranking policies | 7 | 0 |
| Dependent-result lifecycle/concurrency | 4 | 0 |
| Existing cross-fleet suite | 0 | 10 |
| **Total** | **318** | **10** |

The 34-case specification includes the original 20 cases; all **1,956 normal
terminal Final histories** (12 one-race, 216 two-race, 1,728 three-race histories)
inside one independently enumerated test; provisional standings; missing individual
Final scores; removal/re-entry; prefix isolation; actual flexible leaderboards;
win totals/race cells/tracked ranks; first-to-target and correction reopening;
separate discard pools with a discriminating opposite pooled outcome; discard
boundaries and non-default authoritative settings; rejected elimination discards;
and Java serialization followed by a fresh composed ranking calculation.

Domain, domain-common, domain-test and GWT UI projects report **zero errors and
warnings**. Full workspace still has the pre-existing **482 errors / one warning**
from unresolved Igtimi/NMEA bundles; this is not a successful whole-workspace build.

Raw JUnit XML (and the exact MCP summary for the latest in-memory external-policy
run), the assertion-enabled launcher, 139 source snapshots and SHA-256 manifest:
`/home/uhl/data/SAP/sailing/research/bug6218/fortaleza-proposal-20261219/implementation-20261219/verified-v2/`.
The later strengthened race-cell assertion and its 34/34 rerun are preserved in
the adjacent `display-review-v3/` supplement, including the final test source.
This is functional verification, not a performance-acceptance campaign.

## Remaining decisions and delivery boundaries

The full [103-case matrix](TEST_MATRIX.md) remains broader than the executable coverage.
The following are explicit remaining questions, not passing normative assertions:

- Final race rank currently means rank induced by effective corrected scores;
  a unique lowest eligible score earns a win. A tied lowest score earns no
  invented win. Final event instructions must settle score-versus-finish meaning,
  redress, tied wins and simultaneous target attainment. The inherited win-stage
  standard-penalty adjustment and penalty population also need that sporting review.
- The implementation consumes applicable result sources; it does not automatically
  count eligible finishers, abandon/resail insufficient-finisher races, or create
  stage assignments. Unresolved Qualification cutoff ties retain bounds rather
  than gaining promotion by a display name; explicit sporting assignments remain
  authoritative inputs requiring resolution by the event officials.
- Semifinal fallback after Final-source removal is the agreed working assumption,
  not confirmation of final published sailing instructions.
- Existing MongoDB/REST paths store the enum name and reconstruct through the
  factory; the new recipe adds no persisted calculation state. Java serialization
  is tested. A real database round trip, mixed-version deployment, arbitrary
  editable definition persistence/replication/migration, the separate management
  console, result explanations and tutorial recordings remain later coordinated
  #5788 delivery. They are not certified by this preset checkpoint.

Historical extraction commits: `727d5fb` (legacy rule composition), `d946237`
(dependent results/lock review), `bae4be7` (heat interleaving/stage protection).
The original checkpoint had not yet been pushed or benchmarked; subsequent
publication and measurement evidence is summarized at the top of this document.
