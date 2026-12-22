# Implementation proposal against merged bug5788

**Reading status, 22 December:** this document retains the design rationale and
illustrative component names from the original proposal. The production preset,
public result service, shared helpers and explicit stage connections are implemented;
use [the latest checkpoint](IMPLEMENTATION_CHECKPOINT.md) for their actual names,
verification and open delivery work. Further migration of historical callback bridges
remains deferred. "Merged" in this title describes the proposal's main-to-feature
baseline; `bug5788` has not been merged to main.

## 1. What the completed refactor already provides

`ScoringScheme.getLeaderboardRankingPolicy(LeaderboardRankingPolicyContext)` selects an immutable policy
once per calculation. Its public `LeaderboardRankingRule` instances execute in
order through `ComposedLeaderboardTotalRankCalculation`. Third-party bundles may
implement the same interface. `LeaderboardRankingRuleContext` supplies the prepared scores,
discards, requested columns/time, captured and comparison-time leaderboards, and
lazy legacy Opening ranks.

This is the right execution seam. #6218 needs additional **evidence and reusable
algorithms**, rather than another nested sequence of scoring-scheme overrides.
Names below are illustrative proposals, not classes already present.

| Existing code | Reuse / limitation |
|---|---|
| `LeaderboardRankingPolicy`, `LeaderboardRankingRule` | Reuse unchanged ordered execution and public extension contract. |
| `LowPoint.getLeaderboardRankingPolicy` | Reuse Qualification LowPoint score/A8 behavior; a new subclass must explicitly opt into composition. |
| `RaceScoreTieBreaking` | Reuse documented A8 score operations where scopes and semantics agree. Reverse **rank** comparison needs a rank-valued input, not a relabelled points supplier. |
| `LeaderboardRankingRuleContext.getOpeningSeriesRanks()` | Preserve for legacy consumers. It selects non-Medal columns via a callback and returns sequential integers after sorting; this is not an explicit independent Qualification sporting result. |
| `AbstractLeaderboardTotalRankCalculation` | Preserve eager existing score preparation, callback order and fleet prerequisite for all legacy presets. Add isolated calculation-local evidence access for the new format. |
| `LowPointWithEliminatingMedalSeriesWithPromotions` | Characterization reference, not new-format implementation: positional promotion counts and recursive previous-stage ties do not express S15/S17/S18. |
| `LowPointFirstToWinTwoRaces` | Characterization reference: threshold-conditioned pair comparison, points fallback and carry tie-breaking differ from S12/S14. |
| `ScoringScheme.isWin/getWinCount` | Existing effective-score/display-order implementation is not sufficient evidence for tied winners or unresolved rank-versus-score meaning. Reuse score production, define the new win recognition contract explicitly. |

The new scheme can use a named, versioned recipe backed by these components. If
the existing application still needs a `ScoringSchemeType` value for selection,
add one compatibility preset/adapter for the new format. That must not turn the
rule or result-algorithm API back into a central closed enum. Full external-scheme
discovery and editable persistence remain part of the coordinated #5788 work.

## 2. Explicit result definitions

Model four sporting results and one overall classification:

```
Qualification: original entrant population; explicit Qualification columns;
               points; usual configured discard pools; total -> A8.1 -> A8.2
Quarterfinal:  actual five-stage-member population; one applicable race;
               race result -> Qualification rank
Semifinal:     actual five-stage-member population; one applicable race;
               race result -> Qualification rank
Final:         actual four-stage-member population; up to three applicable races;
               earned-win carry column; wins -> reverse race ranks -> Qualification
Overall:       completion-dependent bands -> the appropriate result within a band
```

These reference stable result/stage/column identities. A structural Series is a
convenient binding, not the rule identity. Qualification can span structural
Series if explicitly configured. A flexible leaderboard uses the same definitions
bound to column groups and requires no synthetic Regatta. Renaming, localizing or
reordering displayed labels must not change scope identity.

Define ranking-relevant connections once, **hard-coded in the scoring scheme
for this implementation**, as Axel requests:

- Qualification 1–2 → Final, credit 1 each, bypass intermediate stages.
- Qualification 3–5 → Semifinal, no Final credit.
- Qualification 6–10 → Quarterfinal.
- Quarterfinal top two → Semifinal; Semifinal top two → Final.
- Each non-advancing population → the appropriate final-classification band.

Actual assignments remain inputs. These relationships explain entitlements and
rank protection; the scorer does not generate or overwrite race assignments.
Use the established Final carry column for **manually entered** earned wins
(ordinary entries 1,1,0,0). Axel explicitly accepts retaining manual entry;
the promotion mechanism does not automatically award or overwrite carry values.
An editable Series promotion property can be considered later; no
promotion editor/schema migration is needed to deliver this preset.

Qualification discards remain ordinary authoritative model configuration. The
PDF fixture uses [5,10]; the scheme must not force that schedule on every event.
Separate Preliminary/Elimination pools remain distinct even when both belong to
one Qualification result. The cross-Series bracket/Marathon constraint problem
remains the existing follow-up: two Marathon races may contribute to a broader
pool while at most one can be excluded. Do not make that refactoring a new
prerequisite for the hard-coded promotion preset or flatten its constraints.

The new recipe must give Quarterfinal/Semifinal/Final explicit empty discard
rules. A non-null Series rule, even empty thresholds, activates the existing
per-Series behavior; do not accidentally fall back to the root Qualification
discard budget. Non-default authoritative settings must be reflected in a bound
definition or reported as an incompatible recipe, never silently overwritten.

## 3. Small reusable components

| Proposed component | Precise responsibility |
|---|---|
| `IndependentResultDefinition` / result reference | Declares population, column scope, cutoff, points/discards/policy and dependencies. |
| Calculation-local `ResultResolver` | Lazily evaluates a referenced result once for the calculation, detects dependency cycles, returns immutable sporting evidence; no global/per-competitor cache. |
| `StageEvidence` | Applicable race sequence, completion/abandonment/resail evidence, actual members, sporting ranks, eligible winners, initial/raced wins and target attainment. |
| `IndependentResultRankRule` | Compares the referenced sporting result, never a display-sorted row index; undecided source ties remain undecided. |
| `ReverseRaceRankRule` | Walks the same ordered Final columns for both competitors in reverse; compares ranks at the first difference; equal ranks continue. Never zip separately filtered non-null lists. |
| `WinCountRule` | Compares the scoped sum of initial credits and Final wins, descending, including comparisons between two below-target competitors. |
| `ClassificationBandRule` | Compares completion-dependent band positions; direct promotion and incomplete-stage fallback are explicit. |
| `StageResultOrderRule` | Within the selected band, delegates to its appropriate independent result or source order. |
| Result explanation | Records the deciding criterion, referenced stage/race, values and provisional/incomplete status from the same calculation used for ranking. |

Do not add new algorithms for simple constants such as 2 wins, 3 maximum races,
or direct-entry rank ranges. They can be internal component parameters supplied
by the hard-coded scoring scheme. Win recognition, rank-based
reverse chronology and completion-dependent classification are distinct behaviors
with documented contracts.

### Shared promotion and incomplete-event classification across formats

**21 December status:** the historical presets now select composed ranking
policies and share win, heat and promotion helpers, while retaining selected
legacy callback bridges. The assessment in
[Further historical elimination migration](../HISTORICAL_ELIMINATION_MIGRATION.md)
describes the next step beyond those bridges, including compatibility differences
that the proposed shared design below must express explicitly.

Axel's follow-up makes eventual implementation sharing an explicit design goal:
the old iQFOiL Quarterfinal/Semifinal/Grand Final formats, the old Kite format
with two win-based Semifinal heats and a win-based Grand Final, and the new
#6218 format should reuse their common promotion/ranking mechanisms. Fixed
scheme parameters for this delivery are compatible with that goal; they must
not become separate copied promotion algorithms.

Use immutable promotion connections interpreted by shared calculation-local
logic. Each connection identifies its source sporting result, qualifying rank
range/count, destination stage (and heat where applicable), and the intervening
stages bypassed. Sources may be the independent Qualification result, a single
elimination race, or the independent result of one Semifinal heat. A destination
can combine direct qualifiers and advancers from several sources. These are
internal scheme-owned parameters initially, with precise public contracts for
independently supplied components; no new authoring property is required.

The shared logic derives ranking entitlements and classification bands from
those connections and applicable stage evidence. In particular:

- A direct qualifier remains better than competitors still racing an earlier
  stage even before the destination has a scored race. Entering a carry value
  or assigning the qualifier to a race is not required for that protection.
- A carry-only or assignment-only destination cannot silently replace the
  appropriate earlier-stage order. The new unsailed-Final fixtures expose both
  missing direct-entry protection and this premature activation separately.
- A sailed live stage uses its provisional sporting result while racing is
  expected to complete. Failure to reach a win target yet is not event abortion.
  The 21 December executable follow-up covers evolving Quarterfinal/Semifinal
  results: q1–q5/q1–q2 retain their respective direct-entry protection while
  leaders change and individual scores disappear. Both manual corrections and
  mocked live tracking exercise P16/P17; see the
  [implementation checkpoint](IMPLEMENTATION_CHECKPOINT.md#21-december-live-quarterfinalsemifinal-review-follow-up).
- When a later result is absent/inapplicable, classification uses the source
  results and protection bands prescribed by that format's incomplete-event
  policy. Remove/invalidate aborted results through the agreed model operations;
  retain the direct qualifiers' entitlements and discard inapplicable win/rank
  evidence. The shared mechanism should support the old formats' established
  fallback semantics as well as S15/S17/S18, rather than apply the new PDF to
  every historical event.
- Source rank ties and advancement cutoffs consume sporting ranks with the
  correct original population/discards. A display-name tie-break cannot invent
  an advancement entitlement. Assignment remains an external input; the ranking
  component does not create races or move competitors between heats.

Stage scoring, tie resolution, and cross-heat classification remain independently
composable responsibilities. A one-race iQFOiL stage and a multi-race Kite heat
can feed the same promotion mechanism. Win counting, manual carry consumption,
and reverse-race evidence traversal can be shared where their sporting contracts
agree. The old Kite heat-local win comparison and subsequent interleaving of
heat results must retain their own population and cross-fleet semantics. Likewise,
legacy previous-stage tie fallback, new direct Qualification fallback, and any
score-versus-rank differences must remain explicit policies rather than branches
hidden inside a common promotion rule. Do not infer historical incomplete-event
rules merely from the shape of the stage graph.

Migration acceptance is therefore two-layered: hand-checked shared-component
examples for direct promotion, multiple advancement sources, and absent/live/
invalidated destination results; then whole-leaderboard characterization for
each old preset, including two Semifinal heats, carries, ties and incomplete
stages. Preserve all 28 existing presets' outcomes and authoritative settings.
Only migrate an old preset once those checks pass. The implemented #6218 preset
and completed historical helper sharing do not constitute the further historical
callback migration proposed here.

### Public API and ownership

The implemented `LeaderboardRankingRuleContext.getResult(RankingResultDefinition)`
and `CalculationLocalRankingResults` provide the following public read-only service.
The original design requirements remain: add dependent-result/evidence access to the calculation
context through an additive, compatibility-conscious API. Preserve existing
context methods and external implementors; a default capability accessor or
optional extended context is preferable to adding an unimplemented abstract
method. Independently supplied rules must be able to consume the service without
downcasting to package-private calculations or extending central enums.

Definitions/rules stay immutable and reusable across threads. Computed results
belong to the owning comparator/result calculation, not fields of shared rules.
Selecting `getLeaderboardRankingPolicy` still does not evaluate scores/dependencies or invoke
the comparator's virtual leaderboard accessor. Do not put a mutable lazy result
inside a rule closure as a shortcut around the context boundary.

Keep three operations separate:

1. New calculation scope: evaluate its own scores/discards.
2. Tie-only view: filter evidence while retaining the governing discard decisions.
3. Independent result: use its own original population, policy and configured discard pools.

The independent Qualification node is requested when inferred stage membership or
a tie needs it; that may be earlier than tie-breaking. Laziness means “only when
needed,” not “only on ties.” Preserve the legacy Opening supplier's existing
lazy behavior for old policies. Independent result dependencies form an acyclic
graph: Overall → stage results; Final/Semifinal/Quarterfinal → Qualification.
Stage completion/progression evidence may also consume preceding stage results;
Qualification must never depend on a consuming stage or Overall.

The 22 December implementation separates immutable activation/observed membership
from lazy reached-stage definitions. Known finalists compare directly in their stage,
receiving Qualification as a lazy comparator. Complete source-stage orders are
materialized only for advancement inference; their dependencies strictly decrease
the stage index. Carries remain supplied inputs. This defers ranking, not the existing
constructor's score/discard capture; that separate optimization is P3 #6385 after Fortaleza.

### Sporting equality

An independent result must expose sporting comparison/tie status separately from
display order. Do not reuse the old Opening map as though its sequential sorted
indices prove distinct sporting ranks. Implement enough internal evidence for
the new format's unresolved cutoff/win cases; this does not require changing the
legacy public rank contracts for every scheme or prematurely delivering #1024.

Do not turn the existing floating-point tolerance into whole-field equivalence
classes: its equality is not transitive. Preserve legacy comparisons, and define
which complete sporting evidence supports a distinct Qualification rank. Exact
integer/half-point test fixtures avoid accidental tolerance assumptions; retain
the decimal and legacy epsilon regression fixtures separately.

## 4. Policy composition and the fleet prerequisite

Schematic sequences:

```
Qualification: AUTHORITATIVE_FLEETS -> net total -> Qualification A8.1 -> A8.2
Quarterfinal:  AUTHORITATIVE_FLEETS -> race result -> Qualification result
Semifinal:     AUTHORITATIVE_FLEETS -> race result -> Qualification result
Final:         AUTHORITATIVE_FLEETS -> valid winner/target handling -> wins
                 -> reverse Final ranks -> Qualification result
Overall:       AUTHORITATIVE_FLEETS -> classification band -> band's result
```

The optional stable display fallback is terminal and belongs to presentation;
dependent sporting results must not include it as a sporting decision. Return
negative for the first argument ranking **better**, positive for worse, zero when
undecided. All branches of an active policy operate on the same result/status
snapshot; do not infer which phase is active separately for each compared pair.

**Important implementation constraint:** `LeaderboardRankingPolicy` currently mandates the
exact standard authoritative-fleet rule first because preparation can stop early.
Do not move it after classification, remove validation, or consume incomplete
pair evidence. For this single-field format, binding must ensure no contradictory
ordered fleets preempt its sporting stage classification; future uncompleted
stage assignments must not decide Qualification fallback. Use actual unordered
Qualification racing fleets and appropriate stage validity/scope bindings.
Respect any actual ordered-fleet settings through the result definition/preparation
adapter; there is no identified Fortaleza-specific fleet-order variation.
An arbitrary earlier Gold/Silver decision cannot simply be undone by a later
ranking rule. Preserve the legacy path, including known-fleet provisional behavior.

Likewise, omit the ordinary `LATEST_MEDAL_STAGE`, provisional participation,
total-points and Medal-subtotal sequence from the new overall classification.
Their pairwise “has a score” behavior cannot implement the PDF's completed-stage
bands. Keep those rules intact for the existing presets.

## 5. Status, replay and correction handling

Use race-log status, pass/abandonment information and existing membership/result
inputs, rather than a non-null score or number of defined columns, to identify
applicable completed races. `RaceLogRaceStatus.FINISHED` describes a race; it does
not mean the first-to-two Final has finished or the event has closed incomplete.
Manually scored leaderboards need equivalent explicit completion input.

Axel's follow-up fixes the live behavior and narrows aborted-Final handling:

- Live/provisional results assume racing will complete and rank on valid Final
  evidence already available, even before anyone has two wins.
- For an aborted Final, the working assumption is Semifinal fallback, obtained
  by removing/invalidating Final results through existing model operations.
- Historical race-prefix requests continue to select only their applicable input.

The initial implementation therefore does not require a new persisted closure
flag or an automatic closed-event branch over otherwise identical valid scores.
Verify which existing operation makes both manually entered and tracked Final
results inapplicable; clearing only one source may otherwise reveal the other.
Carry cells and assignments alone must not keep an invalidated Final active.
Do not inspect future Final results to classify an earlier replay. Race chronology
is the declared stage sequence, not lexical column labels or wall-clock finish
timestamps; a resailed attempt replaces the abandoned attempt's contribution.

Correction changes require a new calculation: update wins, gold attainment,
stage ranking, fallback and explanations coherently. Preserve existing score
correction precedence and the application's replay contract. If an old completed
race result is overturned, reevaluate the valid sequence; do not freeze a stale
winner or let an old asynchronous result undo a newer one. Data after the first
valid target crossing is not silently accumulated into a different winner.

## 6. Points, totals and delivery integration

Preserve the existing display convention as an explicit acceptance requirement:

- Final race columns display ordinary rank/score, as in historical Kite.
- Their leg columns display rank within the race.
- The earned-win carry column displays 1,1,0,0 for the ordinary four-finalist case.
- Only the contribution to the Final sum is mapped to wins (ordinarily 1/0);
  the sum displays accumulated wins, including that carry exactly once.
- Qualification retains ordinary score/discard display.

The underlying effective race result and rank remain available for tie-breaking.
For example, two non-winners retain their visible scores of 2 and 3 even though
both races contribute zero wins to their totals. For F02, A's Final race cell
shows 4, its finish-leg rank is 4, its carry cell is 1, and its Final total is 1.
A still takes silver. This is Axel's 20 December decision to retain the accepted
historical display; the earlier proposed race-cell win projection is superseded.

The existing `LowPointFirstToWinThreeRaces.getNetPointsForScoreSum` and
`getWinCount` are source references for win contributions and carry semantics. Reuse the
existing display/data-transfer conventions; verify the actual race-column and
leg-column outputs end to end rather than infer display behavior from totals.

Follow the coordinated #5788 migration design: a typed runtime metric, explicit
legacy scalar projection, and descriptors/explanations identifying which metric
is displayed. No mass rename of historic totals or separately authoritative
persisted win-total backfill is needed. Event-level carried points and historical
carry columns retain their established meaning for old schemes.

Shipping the preset includes existing recipe discovery/selection, persistence and replication,
restart/import/export replay, compatible REST (especially
`/sailingserver/api/v1/regattas`), both administration frontends, and
LeaderboardPanel display/explanations. New Series promotion fields/editors are
deferred by Axel's time/complexity decision. The wider #5788 authorable
configuration work remains a follow-on rather than a prerequisite added here.
A future authorable configuration must resolve
from the same authoritative definitions as this preset; avoid storing an
independently editable second copy of progression or discard settings. Preserve
all 28 existing preset names/descriptions and behavior. Add the new format's
English/German descriptions and update the Wiki/S3 tutorial workflow when the
authoring integration is ready.

## 7. Original implementation sequence and acceptance

The sequence below records the original plan. The preset, runtime components,
serialization/specification tests and separate-bundle checks are now implemented.
Use [the checkpoint](IMPLEMENTATION_CHECKPOINT.md) for completed verification and
[the review entry](README.md#remaining-review-and-delivery-work) for outstanding
sporting and delivery acceptance. The later measured helper/result reuse and
demand-driven work supersede the original performance scope in item 6.

1. **Apply clarified scope and remaining interpretations.** Preserve wins/ranks
   display, ordinary discard configuration, hard-coded promotions and the carry
   column. Live behavior follows Axel's instruction; aborted-Final fallback is
   the working assumption. Retain explicit tests for remaining sporting questions.
2. **Add result/rank/status evidence.** Prove independent Qualification population,
   discard isolation, lazy reuse/cycle rejection, true ties and resail completion;
   verify an independent OSGi bundle can consume the exported contracts.
3. **Implement parameterized sporting components.** Scoped rank fallback,
   reverse-race ranks, credits/wins/target, promotion-aware classification bands.
   Keep code and Javadoc narrow enough to reuse in later #6219/#6343/#6344 work.
4. **Compose the named #6218 recipe.** Complete all hand-calculated event paths
   plus the exhaustive ordinary Final suite, real regatta/flexible leaderboards,
   penalties, replay, corrections and status transitions.
5. **Integrate the preset.** Persistence/replication and existing APIs/admin
   selection, win/rank display, explanations and documentation. General editable
   promotion configuration remains deferred.
6. **Verify compatibility.** All-28-scheme production/synthetic suites, whole
   leaderboards, actual flexible implementations and assertions enabled; check
   Eclipse warnings as well as errors. Rebase the test-count expectation on the
   merged source, not the old 262 count. Timing acceptance remains a separately
   authorized quiet comparison; no per-competitor caching is part of this work.

Each test's expected sporting result comes from SPECIFICATION.md and its literal
fixture, not by asking a second instance of the production comparator. Explain
the decisive rule/race as well as the final rank, so a coincidentally correct
ordering cannot hide the wrong hierarchy.

## 8. Concurrency review required during implementation

The original proposal changed no synchronization. The implemented lazy evidence and
its subsequent demand-driven change have now received the mandatory caller/callee
[deadlock review](DEPENDENT_RESULT_LOCK_REVIEW.md), including deterministic resolver
regressions. The following requirements still apply to future changes. In particular,
the legacy Opening supplier holds its monitor while sorting and invoking scheme
callbacks. Do not call the new result resolver from there in a way that re-enters
an unfinished dependent result or waits for a thread needing that monitor/domain
lock. Trace score suppliers, listeners, serialization, race-log access, cache
futures and comparator callbacks, not just the resolver's own lock.

Prefer calculation-local immutable dependency results without background waits.
If shared lazy initialization or invalidation is necessary, document the exact
lock order and add deterministic latch-controlled tests for reverse acquisition,
reentrant dependency requests, concurrent updates and overlapping lifecycle
transitions. Passing ordinary ranking tests alone is not evidence of deadlock
freedom. Record the review and any unresolved risk in the implementation handoff.
