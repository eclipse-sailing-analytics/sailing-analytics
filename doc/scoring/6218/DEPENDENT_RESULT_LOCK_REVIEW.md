# Calculation-local dependent results: lock review, 19 December 2026

The dated sections retain the evolution of the implementation. For the final
22 December dependency graph, see [the demand-driven follow-up](#22-december-follow-up-demand-driven-olympic-stage-classification).

## Paths and lock order

`LeaderboardTotalRankComparator.compare` calls the composed calculation, which
prepares pair evidence and dispatches the scheme's rules. A rule can call
`LeaderboardRankingRuleContext.getResult`; the calculation delegates to
`CalculationLocalRankingResults.get`. Its completed-result map uses immutable
identity keys (`RankingResultDefinition` cannot override equality/hash code).
Map reads and `putIfAbsent` do not invoke evaluator callbacks. The evaluator runs
**between** those operations with no resolver monitor held. Its dependency path
is thread-local, and the outermost request removes that path even after failure.

The original 19 December ladder evaluator requests Qualification, constructs its independent
calculation with cached effective points and authoritative discard selection,
and compares its original population synchronously. Qualification uses the
ordinary fleet/points/A8 rules, without the display fallback or legacy Opening
supplier. The source evidence does not depend on the consuming ladder. Stage
orders can read column fleets, penalties and score validity; those retain the
existing domain locks. No resolver lock precedes any of them. Completed values
contain private copied maps/lists/rank intervals, with no unfinished state published.

The legacy Opening supplier still has its original order: caller-held domain
locks → private Opening monitor → nested comparator/score callbacks. The new
resolver does not acquire that monitor. An external evaluator may explicitly
request Opening, so the pre-existing obligation remains: a callback holding
Opening must not acquire a domain lock held by a thread waiting for Opening,
or wait for asynchronous work needing either lock. This change cannot prove
arbitrary extension callbacks deadlock-free.

## Competing paths and lifecycle

A monitor/future implementation would introduce a concrete dependency: thread A
begins evaluation and suspends inside a domain callback; thread B, needed for
that callback to complete, requests the same result and waits for A. Here B
instead evaluates independently and publishes a completed result. A's later
`putIfAbsent` returns B's published value and cannot replace it. The deterministic
latch-controlled test suspends A, requires B to finish before releasing A, then
checks both calls return the same published object.

There is no resolver wait, asynchronous submission, listener notification,
serialization callback, read-to-write upgrade, invalidation or mutable reset.
Concurrent first requests may duplicate read-only work by contract. A new
comparator owns a new resolver after corrections; an older calculation cannot
overwrite it. Reentrant A → B → A fails explicitly and leaves no poisoned entry.
Exceptions publish nothing; a later request can retry. Safe publication does not
make mutable domain objects an atomic historical snapshot; callers retain the
existing calculation/locking contract and must rebuild after input changes.

## Verification

Assertion-enabled `CalculationLocalRankingResultsTest`: **4/4 passed**. Tests
cover lazy reuse and calculation isolation, recursive dependencies and cleanup,
retry after failure, and concurrent publication/older-completion behavior.
No new concrete lock inversion was found in the shipped evaluator paths.

## Superseded 19 December Final race-cell projection review

The additional `ScoringScheme.getNetPointsForDisplay` callback is called by
`AbstractLeaderboardWithCache.getLeaderboardEntryDTO` in an existing per-entry
executor task. Its `rankingInfoCache.computeIfAbsent` (when leg details are
requested) and `getEntry` calls have returned before projection starts; the hook
is not inside a concurrent-map mapping function or the course read-lock section.
The coordinator joins entry futures without adding a leaderboard, resolver or
course lock around that wait. The earlier course read lock used to collect leg
ranks is released before entry tasks are submitted.

The shipped projection runs `isWin`, which reads penalty reasons, column fleet
assignments and competitors' effective total points sequentially. Total points
use `ScoreCorrectionImpl.getCorrectedScore`, with the existing tracked-rank
provider when there is no absolute correction. Projection adds no outer lock
around those domain reads, no resolver/Opening request, no nested DTO request,
and no asynchronous task or wait. In particular there is no new ordering
`entry/DTO lock → ranking cache/domain lock`: no entry/DTO lock is held here.
The existing tracking implementation's internal lock/wait contracts still apply;
this is a review of the added callback path, not a proof for arbitrary ranking
metrics or external scoring extensions.

Correction/removal paths still update existing correction maps and notify the
existing cache listeners. `ScoreCorrectionImpl` copies its listener set under
its listener monitor and invokes listeners after releasing that monitor.
Projection neither registers listeners nor publishes into the leaderboard cache;
it returns a scalar into the task's new DTO. There is no new lifecycle reset that
could let an older calculation undo a later input change. Existing DTO-cache
generation/publication behavior is unchanged. The scheme serializes its recipe,
not a projection closure, dependent result or ongoing computation.

No new concrete competing-thread cycle was identified requiring an additional
latch regression. Existing dependent-result latch tests (4/4), DTO cache
invalidation tests (3/3), and the specification's correction reopening and
Final-source removal/re-entry cases pass. Arbitrary extension callbacks must
remain read-only and must not await a DTO/calculation that depends on their own
entry task. No lock upgrade or changed monitor/condition protocol is introduced.

## 20 December: ordinary score display and bundle-safe resolver tests

The race-cell win projection has been removed following the revised display
decision. `getLeaderboardEntryDTO` again copies `entry.getNetPoints()` directly;
it no longer invokes the added scoring callback or its opponent-score reads.
The existing total calculation still calls `getNetPointsForScoreSum` to count
wins. Entry tasks, leg/course locks, listener notifications, future joins and
serialization retain their previous order and lifecycle. Removing the callback
introduces no new lock acquisition, wait, upgrade or competing publication.

The resolver test now obtains the public `LeaderboardRankingRuleContext` from a real
comparator's rule callback, then calls `getResult`. Construction and capture
finish before either worker is submitted. The latch/future sequence remains:
worker A pauses inside the evaluator, worker B must publish before A is released,
then A must return B's object. The test thread holds no domain/resolver lock
during either wait; cleanup releases A before stopping/joining the executor.
Recursive dependencies, retry and independent-calculation checks use the same
public API. Production resolver synchronization and publication are unchanged.

Real separate Equinox test bundles reproduce all four original `IllegalAccessError`
failures and pass all four repaired tests. The domain API is exported by the
framework host; this proves the cross-class-loader access boundary, rather than
claiming a complete local Tycho product build. The ordinary Eclipse launcher also
passes 4/4. Raw evidence is under the durable research directory's
`ci-and-performance-20261220/resolver-bundles-v1/`.

## 21 December: final conditional locals and dinghy dependent Qualification

The resolver's cache hit and miss paths now assign a `final` result in separate
branches. Rechecked the callers (`ComposedLeaderboardTotalRankCalculation`
through `LeaderboardRankingRuleContext.getResult`) and callee
(`RankingResultDefinition.evaluate`): the order remains completed-map read →
thread-local cycle check → synchronous callback outside map operations →
completed-map `putIfAbsent` → thread-local cleanup. There is no resolver-held
lock across callbacks, serialization, listener notification, asynchronous work
or waits; no read-to-write upgrade or new lock-order edge is introduced.

The dinghy finalist evaluator reads selected score validity and fleet assignments;
the separately requested Qualification evaluator constructs an independent
calculation over non-Medal columns. Both retain existing domain read contracts.
Qualification does not request the consuming Finals result. Final tie resolution
requests Qualification lazily, after scoped Finals evidence is exhausted.
No mutable stage lifecycle, shared reset or cross-calculation invalidation is
introduced. Older calculations cannot publish into newer calculations.

The competing A/B paths and reentrant A → B → A case above still apply: B can
publish while A is suspended, and A must adopt B's completed value. The existing
four resolver regressions, including the deterministic latch-controlled older
completion test, passed in the 400-test follow-up verification. Arbitrary external
callbacks retain the documented obligation not to wait on work requiring their
caller-held domain locks. No additional concrete inversion was identified.

## 21 December: leaderboard policy/context naming

Renamed the runtime policy/context types to `LeaderboardRankingPolicy`,
`LeaderboardRankingPolicyContext` and `LeaderboardRankingRuleContext`. Rechecked
the composed calculation's `getResult` delegation, resolver and evaluator path:
only type references changed; completed-map read, cycle check, callback outside
map operations, put-if-absent publication and cleanup retain the order above.
No lock, wait, listener, serialization or asynchronous dependency was introduced,
and reentrant/overlapping requests retain the same lifecycle. The existing four
resolver regressions, including deterministic competing publication, pass after
the rename. All 215 focused extension/resolver/dinghy tests pass; no new concrete
lock-order risk was identified. External callbacks retain the obligations above.

## 22 December: subquadratic results, wins, heats and displayed totals

`IndependentRankingResult` now sorts and groups sporting ties. Construction invokes
the source synchronously without acquiring a monitor; completed arrays/maps are
private. The composed calculation resolves each opted-in column's win counts through
the existing `CalculationLocalRankingResults`. The order remains map read → callback
outside map operations → completed `putIfAbsent`; no scoring callback executes in a
concurrent-map mapping function. The new local `HashMap.computeIfAbsent` calls used
for tracked ranks and display scope do not acquire a monitor or publish unfinished
values to another thread.

At the `d5c63a71d09` checkpoint the Olympic ladder requested Qualification, then
per-stage results; the demand-driven follow-up below supersedes that trigger order. Final evidence
requests per-column wins; its effective race ranks do not request the ladder or
Qualification again. Historical heat evidence requests column wins and, only on an
actual tie, an independent Opening comparator. Cross-heat positions sort each fleet
once using that comparator. No new path requests the legacy synchronized Opening
rank supplier, and none submits asynchronous work or waits for another evaluator.
The earlier legacy-supplier/external-callback limitations above remain applicable.

Display path: `LeaderboardDTOCache.getLeaderboardByName` releases its cache read or
write lock before `future.run()` / `future.get()` and `computeDTO`. The coordinator
has joined race-column ordering tasks and released the course read lock before
preparing displayed totals. Preparation sequentially reads scores, fleet assignments,
tracked ranks and penalties, using a request-local reuse cache; it neither requests
another DTO nor holds a resolver lock. Entry tasks are submitted afterward. For
race-prefix totals, each existing executor task prepares its own function before
the existing short `synchronized(result)` return section. The caller joins futures
without holding that result monitor. Therefore neither the coordinator nor a prefix
worker waits while holding a newly introduced lock needed by the other.

No lock acquisition/upgrade, condition protocol, listener registration, serialization
callback, or mutable invalidation/reset was added. Correction listeners retain their
existing copy-under-lock/notify-after-unlock sequence. Closures and win maps belong
to a comparator or one display request, never to a persisted scheme or a shared
leaderboard field; older calculations cannot overwrite a newer calculation's evidence.
Concurrent resolver requests may still duplicate read-only work, and older completion
adopts the already published value. Reentrant dependency cycles still fail with cleanup.

No new concrete competing-thread deadlock or stale-publication path was found.
The deterministic four-case resolver regressions, including latch-controlled competing
publication and reentrancy/retry, are retained. Snapshot freshness tests rebuild after
corrections; the display/specification suite checks removal and re-entry. This review
does not claim atomicity across concurrent edits to the underlying domain objects or
deadlock freedom for arbitrary external callbacks; their existing contracts apply.

Final verification on frozen production binaries: all four resolver regressions,
three DTO cache invalidation tests, two reuse-cache tests, and the display/removal/
re-entry cases pass in the 538-test focused verification. The viewer and asynchronous
prefix tests also verify that unreviewed leaderboard subclasses retain their virtual
total callbacks. Final Eclipse workspace build has zero errors and warnings.

## 22 December follow-up: demand-driven Olympic stage classification

`EliminationStageRankingRule` now resolves immutable activation/assignment facts
first. A competitor's reached-stage definition checks stages backwards; actual
membership in the latest active stage suffices. The comparison calls that stage's
order directly, supplying Qualification as a lazy comparator. Complete source-stage
results are requested only for missing-membership advancement inference.

Dependency review:

- comparison → completed ladder facts → reached-stage definition;
- reached-stage definition → completed ladder facts → Qualification and/or a
  source-stage result, only where assignments/results are insufficient;
- source-stage result → completed ladder facts → membership in that source stage
  → Qualification or a strictly earlier source-stage result;
- stage comparison → Final evidence → column wins; an unresolved stage comparison
  → Qualification. Qualification uses its independent non-Medal rule sequence and
  never requests the ladder, reached-stage definitions or elimination results.

No stage-result evaluator resolves a competitor's *latest* reached-stage definition;
doing so would create a reverse dependency. Every advancement dependency decreases
the stage index. Ladder construction publishes definitions without evaluating them.
All callbacks still run outside resolver map operations. No monitor, blocking wait,
read-to-write upgrade, asynchronous submission, listener notification or serialization
hook is added. Score validity/fleet/discard callbacks retain their existing domain
read paths; no new lock is held before entering them. The legacy synchronized Opening
supplier is not requested by these Olympic paths.

Concurrent first requests can still duplicate computation. Competing ladder builders
publish completed, immutable facts; consumers receive the winning object and therefore
the same contained definition identities. Older completion cannot replace that object
or publish into a newer calculation. Result removal/correction is handled by rebuilding
the calculation, with no shared mutable reset. The existing resolver's deterministic
latch-controlled competing-publication, reentrancy, failure/retry and isolation tests
remain applicable. No new concrete deadlock or stale-publication path was identified;
arbitrary extension callbacks retain the caller-held-lock obligations above.

Verification: **436 tests passed**, zero failures/skips, including all four resolver
regressions, all 38 Olympic specification cases (live stages, correction reopening,
removal/re-entry and every-pair ordering), and six explicit Qualification-demand
cases. Eclipse build/markers report zero errors/warnings. No new concrete competing
path required an additional latch protocol beyond the retained resolver tests.
