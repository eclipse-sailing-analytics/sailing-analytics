# Calculation-local dependent results: lock review, 19 December 2026

## Paths and lock order

`LeaderboardTotalRankComparator.compare` calls the composed calculation, which
prepares pair evidence and dispatches the scheme's rules. A rule can call
`RankingRuleContext.getResult`; the calculation delegates to
`CalculationLocalRankingResults.get`. Its completed-result map uses immutable
identity keys (`RankingResultDefinition` cannot override equality/hash code).
Map reads and `putIfAbsent` do not invoke evaluator callbacks. The evaluator runs
**between** those operations with no resolver monitor held. Its dependency path
is thread-local, and the outermost request removes that path even after failure.

The new ladder evaluator requests Qualification, constructs its independent
calculation with cached effective points and authoritative discard selection,
and compares its original population synchronously. Qualification uses the
ordinary fleet/points/A8 rules, without the display fallback or legacy Opening
supplier. The source evidence does not depend on the consuming ladder. Stage
orders can read column fleets, penalties and score validity; those retain the
existing domain locks. No resolver lock precedes any of them. Completed values
contain private copied maps/lists/matrices, with no unfinished state published.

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
