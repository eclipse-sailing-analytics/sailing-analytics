# Independent ranking result: complexity review

21 December 2026, `bug5788` at `27e927d84d0`, with the local Javadoc follow-up.
Axel requires avoiding work quadratic in the number of leaderboard competitors.
Address this before further historical elimination migrations.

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

## Finding and measurements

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

## Recommended representation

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

## Contract issue that must be decided explicitly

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

## Follow-through and acceptance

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
