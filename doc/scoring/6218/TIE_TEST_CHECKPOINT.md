# Executable tie specifications — 19 December 2026

Historical tests-first checkpoint. The subsequent authorized
[implementation](IMPLEMENTATION_CHECKPOINT.md) switches the factory to the new
preset and passes all 20 original cases, with expanded verification. Counts and
temporary-factory descriptions below record the original checkpoint unchanged.
The 21 December follow-up in that implementation checkpoint adds four evolving
Quarterfinal/Semifinal cases (manual and mocked tracked inputs), bringing the
complete specification class to 38 passing cases; see matrix P16/P17.

Axel requested **tests first**, before implementing the new composed preset.
[`FormulaKite2026TieSpecificationTest.java`](../../../java/com.sap.sailing.domain.test/src/com/sap/sailing/domain/test/FormulaKite2026TieSpecificationTest.java)
contains 20 active JUnit cases through real production leaderboards. Its temporary
`createCandidateScheme()` endpoint selects `LOW_POINT_FIRST_TO_WIN_THREE_RACES`,
the existing Kite preset with win totals and reverse Medal-race comparison.
Replace this factory with the new composed scheme when it is available. Passing
these cases does not make the legacy preset the #6218 implementation.

## Coverage and observed result

| Test factory | Cases | Sporting expectation | Result |
|---|---:|---|---|
| `openingSeriesNonFinalistsUseBothPartsOfA8` | 2 | Opening-only competitors 11/12 tied on net points: A8.1 best counted scores, then A8.2 when the multisets tie; preserved after Medal racing | 2 pass |
| `quarterfinalDnfTieUsesIndependentQualificationRank` | 3 | Quarterfinalists 8/9 both did not finish (DNF): use Qualification decided by points, A8.1, or A8.2 | 3 pass |
| `equalFinalWinsUseLastThenEarlierFinalRaceRanks` | 3 | Equal wins resolved at Final race 3, race 2, or race 1; later equal penalties must be traversed | 3 pass |
| `oneRaceFinalPenaltyTieUsesQualificationIncludingA8` | 9 | One Final race gives A its second win including one manual carry. C/D have equal zero wins and equal DNF/DNF, disqualified (DSQ)/DSQ, or DNF/DSQ results; use Qualification decided by points, A8.1, or A8.2, despite contrary Semifinal and raw tracked Final order | 9 pass |
| `unsailedFinalProtectsTopTwoAndPreservesSemifinalOrder` | 3 | Qualification 1/2 better than every Semifinalist; retain Semifinal order with empty Final columns, assignments only, or manual carry entries | 3 expected specification failures |

**Total: 17 passed, 3 failed, 0 errors, 0 skipped**, with Java assertions enabled
(`-ea`). The three failures are ordinary assertions, not disabled tests or
assertions that expect production to fail. Legacy
`LeaderboardScoringAndRankingForLowPointThreeMedalWinsTest`: **7 passed** with
the same assertion-enabled launcher.

### Exact missing behavior

Competitor identifiers below are their independently verified Qualification ranks.
All three unsailed-Final cases expect the first ten in this order:

```
1, 2, 7, 6, 5, 4, 3, 10, 9, 8
```

- Empty columns / assignments only actually produce
  `7,6,5,4,3,10,9,8,1,2`: direct qualifiers 1/2 lose their protection.
- Entering manual carries produces `1,2,6,7,5,4,3,10,9,8`: the carry-only Final
  incorrectly replaces Semifinal order 7,6 with Qualification order 6,7.
- Competitors 11–20 remain in Qualification order in all three cases.

These are requirements for the new shared promotion/classification components,
not authorization to change the old preset's historical behavior.

## Fixture independence

Twenty competitors sail six Qualification races with ordinary `[5,10]` discard
configuration; Quarterfinal, Semifinal and Final have explicit empty discard
rules. A separate actual `FlexibleLeaderboardImpl` verifies Qualification over
all twenty entrants before Medal results are introduced. Whole-field order and
all ordered comparator pairs are asserted for both Qualification representations
and for each final event result. Names favor the reverse of Qualification order.

For tied adjacent qualifiers k and k+1, these manually entered score vectors
each discard the common sixth score of 20 and total `5*k+4`:

- A8.1: better `[k-2,k,k+1,k+2,k+3,20]`, worse
  `[k-1,k,k+1,k+1,k+3,20]`. Comparing races backwards instead would favor the
  worse qualifier, so this distinguishes A8.1 from A8.2-only behavior.
- A8.2: better `[k,k-1,k+1,k+2,k+2,20]`, worse
  `[k-1,k,k+1,k+2,k+2,20]`. Equal counted multisets require reverse chronology;
  the latest difference is in Qualification race 2.

Finalists A/B/C/D are qualifiers 1/2/6/7. Their Semifinal order favors D over C;
Qualification favors C. In the three-race Final, C and D win once each before A
wins; B/C/D then each have one win, including B's manual carry. Expected Final
orders are A,D,B,C (deciding last race) and A,D,C,B (earlier-race cases).
One-race penalty fixtures expect A,B,C,D, including the qualification tie cases.
Penalties use actual `setMaxPointsReason` scoring, assert equal non-winning scores
and no penalty win, and assert Final win totals separately from ranking.

**Carried wins remain manual**, as Axel confirmed. Fixtures first assert no
automatically awarded carry value, then explicitly enter `1,1,0,0` through score
corrections and check accumulated wins. Automatic generation is not proposed.

## Reproduction and workspace status

Run the test class as JUnit 5 in `com.sap.sailing.domain.test` with `-ea`.
Verification reused Eclipse launch configuration
`com.sap.sailing.domain.test - com.sap.sailing.domain.test.ScoringSchemeInteractionTest`,
overriding only the target class in a temporary launch copy.

The scoring and test projects have **zero Eclipse errors/warnings**. A full
workspace build still reports **482 errors and one warning** in unrelated Igtimi
and NMEA projects: two workspace bundles cannot be resolved. Refresh, full build,
and closing/reopening the two bundle projects did not resolve this; their source
files were not changed. The warning is an unused logger in Igtimi persistence
amid its unresolved types. Workspace-wide zero-problem acceptance remains open.

No synchronization/locking code was changed. Production Java is unchanged.
