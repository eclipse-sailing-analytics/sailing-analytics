# Reduced-points dinghy Finals

Three selectable presets share `LowPointReducedPointsDinghy` and
`ReducedPointsFinalsRankingRule`. They first compare the entered reduced
Qualification carry plus all selected sailed Finals points. After an equal total:

| `ScoringSchemeType` suffix (prefix `LOW_POINT_REDUCED_POINTS_DINGHY_`) | Decisions in order |
|---|---|
| `FINALS_A8` | Finals A8.1, Finals A8.2, independent Qualification result |
| `FINALS_SUM_THEN_A8` | Finals subtotal, Finals A8.1, Finals A8.2, independent Qualification result |
| `FINALS_A82_ONLY` | Finals A8.2, independent Qualification result |

The carry never contributes to Finals subtotal or A8 evidence. A8.1 compares
scores from best to worst; A8.2 compares the same race columns from last to
first, retaining missing-score positions. Stable display-name ordering is used
only after sporting evidence is exhausted.

## Setup and live results

- Configure one Medal Series with a score reset, factor one and no discards.
  Its first column contains the manually entered reduced Qualification points;
  at most two subsequent columns contain sailed Finals results.
- Binding uses the complete leaderboard's structural order, independent of
  names and of the optional non-discardable carry flag. Selecting a prefix or
  omitting the carry does not rebind the first sailed race as a carry.
- Flexible leaderboards use their first Medal column as the carry. The preset
  supplies their Finals-only total because their columns cannot express a reset.
- Register finalists explicitly. Registration alone does not activate Finals;
  any valid selected Medal score, including carry, activates them event-wide.
  Assigned finalists without scores remain ahead of non-finalists. Scored
  finalists precede wholly unscored finalists; the latter retain Qualification
  ordering. A Qualification-only scope ignores future Finals assignments.
- Ordinary race cells and manually entered carries remain points, not wins.
  There is no automatic points reduction, advancement or inferred abandonment.
  Display totals for a competitor with no valid Finals score retain ordinary
  Qualification points; finalist protection affects rank, not invented scores.
- Recalculate after score corrections. Calculation-local evidence and lazy
  Qualification ranking do not become a persistent snapshot of mutable inputs.

Qualification retains its original population, score factors, carried points
and structural Series discard pools. It is calculated independently from the
resetting Finals total. Contradictory Finals settings are rejected.

## Independent Qualification policy

The three persisted preset identities select **full A8 Qualification**. Finals
A8.2-only does not imply A8.2-only Qualification. `IndependentRankingResult`
now accepts an explicit sporting `LeaderboardRankingPolicy`; its `QualificationTiePolicy`
provides `A8` and `A82_ONLY` compositions without terminal display ordering.
The existing two-argument `qualification` method continues to select full A8.

`LowPointReducedPointsDinghy.createLeaderboardRankingPolicy(context, qualificationPolicy)`
is the runtime extension point for independently selecting Qualification.
Subclasses must explicitly opt in via `getLeaderboardRankingPolicy`; inherited selection
does not silently opt unreviewed subclasses into composition. All six
Qualification/Finals combinations use the same implementation. Today's enum
selector would need three additional identities to persist the A8.2-only
Qualification combinations; it would not need three additional scoring classes.
Separate Series/Regatta configuration and its persistence/editor remain future
#5788 work. Palma and Hyères policy selection must follow their applicable
instructions; the scoring provider's historical behavior is not itself a rule.

## Discriminating examples and Kiel

With `(carry, F1, F2)` values A `(12,1,7)`, B `(14,2,4)`, C `(13,4,3)`, all
totals are 20. Direct A8 gives A/B/C, subtotal-first gives B/C/A, and A8.2-only
gives C/B/A. Ordinary `LOW_POINT` is not an exact implementation of any of
these three sequences: its overall A8.1 can intervene before Finals A8.2.

Kiel's intended repair is **direct Finals A8**, independently of Fortaleza's
pending clarification. Tests retain the accepted pair orders with integer scores:

- Women's Skiff: Steinlein/Bartelheimer `(24,9,1)` precede Schmidt/Schmidt
  `(25,5,4)`, both total 34; confirmed carry offset `25.00001` becomes `25`.
- Men's Skiff: Rual/Amoros `(15,4,8)` precede Butowski/Glogowski `(17,5,5)`, both
  total 27; confirmed second-Final offset `5.001` becomes `5`.

Those original tests are synthetic full-field pair regressions. The 22 December
follow-up also captures the complete local/public results and replays both complete
Skiff leaderboards with direct Finals A8 and only the two offset removals above.
All 142 overall placings are preserved, with only the expected cell/total reductions,
in snapshot and reverse competitor registration order. Six unchanged-scheme baseline
leaderboards also reproduce the captured results (Mixed Dinghy is empty).
Evidence: `lazy-qualification-20261222/kiel-local/` in the durable research root.
Reconstructed Qualification-only, carry-only, first-Final and partial-second-Final
views remain to be checked, as do class-specific Qualification-rule applicability
and release/candidate migration acceptance. These reconstructions use latest captured
corrections; they are not authentic historical live snapshots.
Some retained Kiel split-fleet wording specifies A8.2-only Qualification, so the
three full-A8 presets cannot simply be applied to every Kiel dinghy class.
The ARCHIVE plan pairs an applicable preset change with only confirmed offset
removals, after review/merge and downstream release, before candidate startup.

## Verification scope

`ReducedPointsDinghyScoringTest` covers all three policies with flagged,
unflagged and flexible representations; Finals/Qualification precedence;
original and per-Series Qualification discard pools; carry-only and partial
live standings; manual and mocked tracked changes, loss and re-entry;
historical tracked time, penalties, missing-score alignment, prefixes and
corrections; six runtime policy combinations; factors; ordinary viewer cells;
invalid settings; Kiel pairs; and serialized identity/policy rebuilding.
Complete-order assertions check every ordered competitor pair, including self
comparisons. The tests-first 135-case run against ordinary `LOW_POINT` produced
74 assertion failures and zero errors. Final execution evidence is retained in
the durable research handoff under `dinghy-presets-20261221/`.

21 December verification: **204/204 dinghy cases and 196/196 existing regressions
passed**, with no skips or errors; Eclipse workspace build has zero errors and
zero warnings. Existing regressions include ordinary composition, legacy
callbacks, Olympic live/terminal histories, SCL, production replay and the
dependent-result concurrency/recursion tests.

All 204 dinghy cases also pass in the 22 December 436-test naming/laziness campaign.
See the [review entry point](6218/README.md) for the latest verification and delivery status.
