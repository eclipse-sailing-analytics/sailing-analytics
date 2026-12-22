# Independent ranking result: complexity review

## Demand-driven Qualification follow-up — 22 December 2026

The matrix discussed below was introduced by the assistant in `87efe78845d` on
19 December, not inherited from main. Main's cached Opening order already used
sorting. The earlier before/after gains repair that intermediate `bug5788`
implementation; they are not main-versus-branch performance gains.

The subsequent `d5c63a71d09` ladder still requested Qualification on its first
comparison, even when a Final score decided the pair. The follow-up separates
immutable activation/assignment facts from lazily resolved sporting entitlements:

- `EliminationStageRankingRule.findReachedStage` searches backwards. Actual
  membership in the latest active stage does not request earlier results.
- `compareInStage` supplies Qualification as a lazy comparator. A decisive Final
  comparison cannot trigger Qualification through sorting unrelated stage members.
- Complete source-stage results are requested only for advancement inference.
  Missing membership may still require Qualification/direct-entry rights before
  a tie; a full-field update still has to order Qualification-only competitors.
- The original eager score capture remains. No result is cached across updates.

`LazyQualificationRankingTest` counts real nested-comparison callbacks at 200 and
800 competitors. It covers repeated Final updates, unrelated earlier-stage/Final
ties, active assignments with missing scores, actual fallback/caching, corrections,
and full-field ordering. Four initial demand tests fail on the preserved published
baseline and pass with the change. The expanded focused campaign passes **436 tests**
with zero failures/skips; Eclipse reports zero errors/warnings. The resolver's four
tests include deterministic competing publication and reentrancy. See the
[dependency/lock review](6218/DEPENDENT_RESULT_LOCK_REVIEW.md#22-december-follow-up-demand-driven-olympic-stage-classification).

Matched measurements use ten Qualification races and four finalists, including
fresh comparator construction and score capture on every update. Decisive-Final,
tied-Final and full-field workloads are separate. Raw binaries, source manifests,
commands, assertions, all samples and the initial short-warm-up diagnostic are in
`bug6218/lazy-qualification-20261222/`. These compare `d5c63a71d09` against this
follow-up, not main. Deterministic counts show zero Qualification comparisons for
decisive known-finalist updates, versus approximately 1,470 at 200 competitors and
7,490 at 800 on the baseline. Actual ties and full-field classification still request
Qualification.

### Matched longer-warm-up results

Six fresh JVMs, ordered before/after/after/before/before/after; each workload warms
for at least five seconds **and** 100 operations, followed by three one-second
measurement windows. Each value below is the median of the three per-JVM medians.
One operation includes fresh comparator construction, eager score capture and sorting
four finalists or the whole field. CPU is measured on the executing thread; allocation
is bytes allocated on that thread, not retained heap. MB below means 1,000,000 bytes.

| Workload | Competitors | CPU ms before → after | CPU change | Allocated MB before → after | Allocation change |
|---|---:|---:|---:|---:|---:|
| Decisive Final | 200 | 18.94 → 9.45 | −50.1% | 37.28 → 22.85 | −38.7% |
| Decisive Final | 800 | 237.00 → 132.19 | −44.2% | 498.21 → 321.83 | −35.4% |
| Tied Final | 200 | 19.09 → 17.33 | −9.2% | 37.30 → 37.82 | **+1.4%** |
| Tied Final | 800 | 236.93 → 213.79 | −9.8% | 498.23 → 500.08 | **+0.4%** |
| Whole field | 200 | 19.92 → 17.83 | −10.5% | 37.69 → 38.29 | **+1.6%** |
| Whole field | 800 | 209.16 → 215.56 | **+3.1%** | 499.99 → 502.04 | **+0.4%** |

Decisive-Final Qualification calls are 1,467 → 0 and 7,490 → 0 respectively. Tied-Final
and whole-field workloads still perform approximately 1,480/7,500 Qualification
comparisons. Fresh calculation-local definitions introduce small allocation overhead
when the deferred results are ultimately required; laziness is not a universal win.

**Measurement limits:** both campaigns retain all samples. The initial 1.5-second
warm-up campaign was unstable; the longer campaign still shows substantial differences
between JVMs in timing **and allocation**. For example, 800-competitor whole-field CPU
medians range from 193–385 ms before and 141–262 ms after. The local server's user-approved
restart/race reload overlapped the early forks; host load observations are preserved.
Do not treat the small timing changes as established improvements/regressions or this
as deployment acceptance. The table explicitly includes the observed +3.1% full-field
CPU and allocation increases instead of selecting only the decisive-Final gains.
The eliminated Qualification calls are independently covered by red/green assertions.

Even decisive-Final updates retain eager whole-population score preparation: 800
competitors still cost about 132 ms CPU/322 MB allocated in the reported median.
The older earlier-finisher penalty/suppression scans remain a quadratic cost. Four
times the competitors take about fourteen times the CPU here; this follow-up does
**not** establish a subquadratic bound for the whole update pipeline.

Raw samples, per-fork medians, commands, source/class hashes and host loads are in
`lazy-qualification-20261222/measurements-long-warmup/`; `analysis.json` includes
every window. `final-source-binary-verification.json` confirms the measured production
sources and all 957 domain/common classes match the 436-test final snapshot.

### What remains eager, and where the quadratic work occurs

Constructing `LeaderboardTotalRankComparator` constructs an
`AbstractLeaderboardTotalRankCalculation`. Its constructor immediately loops over
every `leaderboard.getCompetitors()` entry, determines its discards, and fills total
and net scores for every selected race column. This happens before the first pair
comparison, even if the caller subsequently sorts only four finalists. The constructor
on main already performed this preparation; the refactor moved it to the shared
calculation class. The laziness repair defers Qualification **ranking**, not retrieval
of all selected Qualification score cells.

For known finalists whose later-stage results decide the comparison after a score
reset, those Qualification reads are unnecessary to the sporting decision. An already
filled carry column is an input; ranking need not recompute its derivation. The reads
still happen because preparation covers all selected columns before reset and ranking
logic runs. Qualification remains a legitimate dependency for prescribed tie fallback,
advancement inference and earlier-stage competitors in a complete-field ranking; those
cases do not justify eager Qualification reads for every decisive finalist comparison.
Avoiding that preparation is tracked in
[#6385](https://github.com/eclipse-sailing-analytics/sailing-analytics/issues/6385),
a separate **P3 enhancement for after Fortaleza**, not a regression from main or a
#5788/#6218 release blocker. Its benefit with materialized scores must justify the
added complexity of stage-aware score/discard capture; it is independent of #6384.

The outer score-cell loop is O(n × r) for n competitors and r columns if each score
lookup is constant-cost. The problematic lookup path is:

`getTotalPoints` → `ScoreCorrectionImpl` (when tracking is needed) → `getTrackedRank`
→ `getRankImprovedByDisqualificationsOfBetterRankedCompetitors`.

For each sailor, that last method starts at the beginning of the cached tracked order
and scans earlier sailors to account for suppression and penalties that advance those
behind. Retrieving every sailor's adjusted rank therefore inspects 0 + 1 + … + (n−1)
earlier sailors in one populated fleet: n(n−1)/2. This scan still happens when no such
penalty is found. Repeating across r full-fleet races contributes O(r × n²) work before
leaderboard sorting; discard selection can request scores as well. Cached tracked
order avoids re-sorting the race, but does not cache these adjusted-rank prefix scans.
Explicit corrected scores can bypass tracking, so this is not the cost of every input.

`AbstractLeaderboardImpl.java`, including the adjustment loop, is unchanged from
`eclipse/main`. O(n log n) independent-result comparisons do not remove this older
score-retrieval cost. The bound is an implementation limitation, not a sporting
requirement: bulk preparation of adjusted ranks could share a single pass over each
cached order, subject to preserving penalty/suppression, callback and snapshot rules.

This older adjustment cost is tracked separately in
[#6384](https://github.com/eclipse-sailing-analytics/sailing-analytics/issues/6384)
as a **P3 enhancement for consideration after Fortaleza**, with no dependency on
#5788 or #6218. Older races normally have scores materialized through imports or
Race Manager App entry, so repeated tracked-score fallback across many older races
is expected to be uncommon. The synthetic workload above intentionally exercises
that fallback and does not establish its frequency in production.

## Production integration — 22 December 2026

The production implementation on `bug5788` now replaces the ordered-pair matrix
with one sporting sort and tie intervals: O(n log n) source comparisons, O(n)
storage and expected O(1) pair/rank-bound queries. `IndependentRankingResult`
documents the lawful-comparator prerequisite and leaves sporting ties unresolved.
The existing score tolerance and deliberate fractional/epsilon corrections remain.

Called helpers also use calculation-local evidence:

- `FleetRaceRanking` captures each scored competitor once and sorts within fleet
  identity groups. Historical Kite retains tracked-order tie-breaking; Olympic
  2026 retains equal effective ranks and requires a unique, penalty-eligible
  winner. Disqualifying that leader does not manufacture a runner-up win.
- Concrete historical first-to-three/A8.2-only, Olympic 2026 and Sailing Champions
  League 2022 schemes opt into bulk win counts. The composed calculation preserves
  deferred resets and falls back to the existing callbacks for unreviewed schemes.
  SCL keeps the leaderboard's existing race-order callback, including its supplied
  versus internally read points distinction, but invokes it once per column.
- Olympic Final scope, wins and effective race ranks are prepared once. Historical
  cross-heat positions sort copied fleet populations once, with full-Series scope
  and lazy Opening tie-breaking retained. SCL caches whether anyone met the target.
- Viewer row totals and asynchronous race-prefix totals use request-local win
  preparation. They retain fractional carry display, authoritative discards and
  deferred score resets. Exact reviewed leaderboard and scheme classes opt in;
  other subclasses retain virtual total callbacks. Single-competitor public
  callbacks remain available and supply the display-equivalence oracle.

For fixed race/stage counts, the optimized ranking helpers perform O(n log n)
population work rather than nesting a population scan inside every comparison.
Race-prefix calculations repeat preparation per prefix, so their dependence on
the number of race columns is unchanged. External score/tracking callbacks have
their own costs; this is not an unconditional bound on arbitrary extensions.

Verification and matched actual-production measurement evidence is retained under
`bug6218/subquadratic-integration-20261222/`. The added tests cover 200/400/800
competitors, source-comparison/population budgets, complete pair/rank-bound
equivalence, advancement boundaries, epsilon corrections, per-fleet wins, and
real viewer/prefix display paths. See also the
[callback and lock review](6218/DEPENDENT_RESULT_LOCK_REVIEW.md#22-december-subquadratic-results-wins-heats-and-displayed-totals).

### Actual production constructor measurements

Three before and three after JVMs, interleaved, each with three samples; the table
shows the median of per-JVM medians. The source comparator is the real prepared
full-A8 calculation over ten races. Every pair decision and rank interval was
checked independently before timing. These are integrated production classes,
not the earlier substitute prototype. Allocation includes temporary allocations.

| Competitors | Source calls before → after | Caller CPU before → after | Allocated MB before → after |
|---:|---:|---:|---:|
| 200 | 39,800 → 1,420 | 171.30 → 4.68 ms | 130.72 → 4.67 |
| 400 | 159,600 → 3,032 | 631.27 → 11.23 ms | 540.77 → 10.30 |
| 800 | 639,200 → 6,239 | 2,764.43 → 33.63 ms | 2,165.70 → 21.19 |

Raw evidence: `subquadratic-integration-20261222/production-measurements/`,
including frozen before/after binaries, hashes, commands, samples and summaries.
This first after snapshot predates the final display-only corrections; the
constructor and measured ranking path are the integrated production versions.
These short shared-workstation diagnostics establish the removed work/allocation;
they do not replace deployment performance acceptance.

The initial whole-calculation probe used `MockedTrackedRaceWithStartTimeAndRanks`,
which reconstructs a complete rank map, including repeated linear rank searches,
on every score lookup. A retained CPU sample profile located the dominant cost
there. `TrackedRaceImpl` caches that map. The follow-up probe retains an identical
synthetic tracked order on both sides and runs the real whole-field leaderboard
pipeline. Preserve the original samples as fixture diagnostics rather than report
their scaling as the production tracking cache's behavior.

### Whole-calculation diagnostic and remaining boundary

The corrected cached-tracking probe uses the final frozen production binaries,
ten Qualification races, empty Quarterfinal/Semifinal columns, entered carries
and one active four-competitor Final race. Each before/after JVM checks the full
field's order, then measures construction plus sorting. Same three-fork median
method as above:

| Competitors | Caller CPU before → after | Allocated MB before → after |
|---:|---:|---:|
| 200 | 141.55 → 19.97 ms | 101.68 → 15.13 |
| 400 | 514.14 → 57.67 ms | 387.41 → 41.53 |
| 800 | 2,131.08 → 149.17 ms | 1,539.73 → 124.89 |

Evidence: `subquadratic-integration-20261222/cached-tracking-measurements-v2/`.
This is the actual leaderboard pipeline with synthetic cached tracking inputs,
not a live-server acceptance run. It demonstrates a substantial whole-calculation
improvement, **not a claim that every existing score callback is subquadratic**.
In particular, `AbstractLeaderboardImpl.getTrackedRank` still invokes
`getRankImprovedByDisqualificationsOfBetterRankedCompetitors`, scanning earlier
finishers for every requested sailor. That pre-existing score-preparation path
remains quadratic within a populated fleet even when the tracked order is cached.
It is separate from the now-integrated independent-result and ranking-helper
optimization; a strict whole-pipeline subquadratic guarantee remains open.

### Final verification and publication state

The frozen-build campaign passed **517 tests** in 18 classes. The strengthened
viewer/prefix subclass-override suite passed 6 tests (replacing its earlier 5),
and the two historical low-point/three-Medal-win suites passed 20: **538 distinct
tests passed, zero failures or skips**. Production sources are identical across
these frozen runs; only the added subclass-override test differs. Tests cover
the Olympic specification, ordinary and dinghy policies, Sailing Champions
League, production replays, callback compatibility, dependent-result concurrency,
viewer/prefix totals, cache invalidation and 200/400/800 population budgets.
Final Eclipse workspace build: **zero errors and zero warnings**.

Changes are integrated on `bug5788`. The earlier green CI on `7d726e097ea`
does not verify this work. Review and exact-head CI after
publication, followed by the agreed merge/release/ARCHIVE sequence, remain required.

## Historical assessment — 21 December 2026

The remainder records `bug5788` at `27e927d84d0`, before integration. Its prototype
measurements and unapplied status statements describe that earlier assessment.

**Subsequent direction:** Axel explicitly asks to set floating-point divergence
aside. Continue the performance work as part of a Fortaleza-focused first delivery;
the numerical discussion below records the diagnostic finding, not an active
release blocker. Further historical-format migrations follow that delivery.

**Explicit compatibility requirement:** deliberate epsilon score corrections
remain supported. The existing `1e-10` roundoff threshold predates this work:
commit `d1e4fb3e749a` (21 October 2019, bug5145) introduced it in
`AbstractScoringSchemeImpl.ScoreComparator`. Corrections such as `0.00001`,
`0.0001` and `0.001` are much larger and remain distinguishable. Performance
work must preserve fractional score values and their ordering without adding
rounding or increasing tolerance; add explicit regression coverage for this.
The numerical-normalization recommendation below is deferred, not authorized.

### Finding and measurements

`IndependentRankingResult` evaluates `n * (n - 1)` comparisons and allocates an
`int[n][n]` matrix on construction. At 200 competitors this means 39,800 source
comparisons and 160,000 bytes for matrix integers alone. Score comparison also
allocates lists, score pairs and rule evidence and walks selected race columns.
Calculation-local reuse and lazy construction reduce frequency, not complexity.

The 20 December benchmark did not exercise this independent Qualification path;
its green semantic checks and ordinary-preset timings do not establish this
constructor's performance. The 21 December diagnostic measures the actual
constructor against an isolated sort-and-tied-group prototype, using an already
prepared source comparator. Three sequential SAP JVM 8 processes, alternating
algorithm order, one-second warmup per case and three half-second samples per
case produced these medians of per-process medians:

| Workload | Existing matrix | Sort and tied groups |
|---|---:|---:|
| 200 competitors, cheap integer order: comparisons | 39,800 | 1,473 |
| 400 competitors, cheap integer order: comparisons | 159,600 | 3,363 |
| 800 competitors, cheap integer order: comparisons | 639,200 | 7,476 |
| 200 competitors, ten Qualification races, real prepared A8: comparisons | 39,800 | 1,396 |
| Same A8 fixture: construction wall time | 118.0 ms | 4.35 ms |
| Same A8 fixture: allocated bytes per construction | 130,724,530 | 4,593,680 |

The A8 fixture uses cyclic integer scores: all totals and best-score vectors tie;
last-race comparisons produce ten unresolved groups. This deliberately exercises
expensive ties. Comparator construction, score capture and result verification
are outside timing. Allocated bytes include temporary comparison objects, not
just retained result storage. This is a short diagnostic, not an end-to-end
production benchmark or stable-host performance acceptance. Warmup and host
variation remain visible in the retained samples. Comparison counts establish
the algorithmic difference independently of timing.

### Recommended representation (subsequently integrated)

For a comparator satisfying Java's comparison contract:

1. Copy the original source population and sort once using sporting rules only.
2. Walk the sorted competitors once to find groups still tied by those rules.
3. Give every member the group's first and last one-based positions. For
   `A, (B=C), D`, retain `1..1, 2..3, 2..3, 4..4`.
4. Store the group order and rank interval per competitor. Compare group orders
   and read rank bounds without further source comparisons.

Construction uses O(n log n) source comparisons and O(n) additional storage;
ordinary hash-map lookups make later queries expected O(1). Comparator cost is
additional: sorting alone does not remove expensive work *inside* a comparison.
Name/sail-number display order must not split sporting ties. Keep eager score
preparation, original source populations and calculation-local lazy resolution.

### Comparator-contract finding (roundoff divergence subsequently set aside)

The old implementation deliberately stores direct comparisons even when they
do not form one consistent order. The existing score comparator treats score
differences below `1e-10` as equal. Using actual `LowPoint.getScoreComparator`,
the probe demonstrates:

| Competitor | Score | Existing direct-count bounds |
|---|---|---|
| A | `1.0` | 1..2 |
| B | `1.0 + 0.75e-10` | 1..3 |
| C | `1.0 + 1.5e-10` | 2..3 |

A ties B and B ties C, but A beats C. No partition into tied groups can preserve
all three answers. The prototype grouping A/B makes C third and loses B/C's
tie; joining adjacent ties into one group instead loses A/C's decisive result.
This is a source-comparator issue, not a reason to retain quadratic construction.
Arbitrary black-box comparisons cannot in general supply all exact direct-count
ranks in subquadratic time: an unexamined comparison can change a rank.

Recommend making a consistent sporting order the result's explicit prerequisite
and deciding numerical normalization at the score-policy boundary. Do not
silently remove the established roundoff tolerance or impose decimal rounding on
every scoring scheme. A score-aware ordered index can preserve some individual
tolerance comparisons efficiently, but the generic composed comparator may use
additional tie criteria; a solution for one scalar score is not a general fix.

Compare-only consumers (dinghy Finals and the Sailing Champions League fallback)
do not require rank bounds at all. They can use a separately prepared source
comparison directly, avoiding whole-field result construction; any retained
context must still satisfy snapshot and callback contracts. The Olympic ladder
does need rank bounds for direct entry and advancement.

### Original follow-through and acceptance checklist

- Add deterministic comparison-budget regressions for shuffled, sorted, reversed,
  wholly tied and mixed populations at 200, 400 and 800 competitors. Doubling
  population must not quadruple preparation work. Verify no matrix allocation.
- Check pair results and rank intervals against the old implementation for lawful
  comparators, including ties crossing advancement boundaries. Keep the tolerance
  counterexample as an explicit policy decision, not a hidden behavior change.
- Run affected Olympic/SCL/dinghy, public callback and production replay tests.
  Measure fresh result construction and end-to-end leaderboard generation.
- Review the called helpers too: `FirstToWinRaceScope.select` iterates competitors
  and invokes win recognition; the Olympic `isWin` can scan competitors again.
  `effectiveRaceRank` scans the leaderboard on demand, and historical
  `HeatStageRanking.rank` sorts its heat anew for cross-heat comparisons. Prepare
  fleet-local race ranks/winners, win counts, selected race scope and heat results
  once per calculation rather than repeat population work inside comparisons.
  Distinguish the small stage population from the whole leaderboard when measuring.
- Halving the matrix, querying every rank lazily, or replacing it with an unbounded
  pair cache still permits quadratic work and does not meet the requirement.

The isolated prototype passed complete pair/rank-bound checks for six integer
populations (including empty/singleton) and one 200-competitor real A8 population,
in each of three processes. It intentionally exposes the tolerance mismatch.
Production Java has not been changed by this assessment; the previously passing
400 tests are not a verification of a deployed optimization.

Reproducible probe, pinned constructor source, raw samples, commands, hashes and
analysis are under the durable research directory
`bug6218/independent-ranking-performance-20261221/`.
