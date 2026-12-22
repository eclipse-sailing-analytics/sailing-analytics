# Proposed executable specification tests

These are test specifications. The historical [tests-first checkpoint](TIE_TEST_CHECKPOINT.md)
implemented 20 concrete sub-cases, initially 17 passing and three failing.
The subsequent [implementation checkpoint](IMPLEMENTATION_CHECKPOINT.md) has
38 passing cases against the new preset after the 21 December live-stage additions,
including all 20 originals and 1,956 normal terminal Final histories. P16/P17 each
run with manual scores and mocked live tracked ranks. The remaining matrix is not
a claim of passing Java tests.
Each case should cite its S-clause from SPECIFICATION.md in Javadoc and assert
the deciding rule/evidence as well as values and sporting order. Cases under
“Open-interpretation probes” deliberately have conditional expectations.

Axel's follow-up fixes wins/rank display, ordinary discard configuration,
hard-coded promotions with an earned-win carry column, and live standings that
assume racing will complete. Aborted-Final fallback is a working assumption;
test it by removing/invalidating Final results through existing model operations.

## Conventions and fixture construction

- Vectors are chronological awarded race scores unless explicitly called ranks.
  Corrected-score component fixtures need not represent a unique physical finish
  order; separate race-log/finish fixtures exercise score production.
- `A better than B` is a sporting comparison, not a claim that A is overall first.
- For every complete-event fixture, `q1` through `q20` identify competitors whose
  **computed** Qualification ranks are 1 through 20. Build six completed races
  with each `qi` finishing at i in every race: one discard, net `5*i`. Assert those
  Qualification ranks; never inject them as expected-results construction inputs.
- Use literal competitor IDs and deliberately adverse display names. Store
  original score/status/provenance inputs separately from expected result objects.
- `A=q1`, `B=q2`, `C=q10`, `D=q4` in the canonical Final. Credits are `(1,1,0,0)`.
  Enter them in the earned-win carry column and consume them exactly once.
- A true tied race rank remains equal for both competitors; an A7 tie for 2nd/3rd
  has awarded scores 2.5 each. Display row indices are not race ranks.
- Stages use factor 1 and explicitly zero Finals discards. Unless stated
  otherwise, stage memberships/results are complete, no tied winners occur and
  penalties/corrections are absent.

## A. Qualification totals, exclusions and A8

Suggested class: `FortalezaQualificationScoringTest`.

| ID | Input | Required assertions | Source |
|---|---|---|---|
| Q01 | Completed prefix of scores `[1,2,...,12]`, n=0,1,4,5,6,9,10,11,12 | Discard allowances `0,0,0,1,1,1,2,2,2`; numeric sums `0,1,10,10,15,36,36,45,55`. At n=0, zero is an empty accumulator, not evidence of a completed/scored Qualification result. For distinct scores the excluded columns are exactly the last d(n). | S02/S03 |
| Q02 | Twelve defined columns, only four completed; fifth is scheduled/running | No first discard yet. Entering a provisional score alone cannot count as completion. Once fifth completes, exclude the highest eligible score. | S03 |
| Q03 | Nine completed races plus an abandoned attempt and an empty column | One discard. A resailed, completed tenth race gives two; abandoned attempt contributes neither score nor count. | S03 |
| Q04 | Six scores `[1,2,3,4,20,21]`; last is non-excludable DNE | Exclude 20, retain 21, net 31. With ordinary excludable DSQ instead, exclude 21, net 30. | S01/S03 + existing penalty contracts |
| Q05 | A=`[1,3,3,3,4,20]`, B=`[2,2,2,4,4,19]` | Net 14 each; discard last race; A better by A8.1 (1 versus 2), despite B's better last/excluded score. | S13/A8.1 |
| Q06 | A=`[1,2,5,6,7,20]`, B=`[1,3,4,6,7,19]` | Net 21 each; same best score 1; A better at second sorted score 2 versus 3. Continue past equal leading entries. | S13/A8.1 |
| Q07 | A=`[1,2,3,4,5,20]`, B=`[5,4,3,2,1,21]` | Net 15 and identical counting multisets; A better by excluded last race, 20 versus 21. | S13/A8.2 |
| Q08 | A=`[1,2,3,4,5,21]`, B=`[1,2,3,5,4,21]` | Net 15; last scores tie; B better by R5, 4 versus 5. | S13/A8.2 |
| Q09 | A=`[2,1,3,4,5,21]`, B=`[1,2,3,4,5,21]` | Net 15; identical sorted counts; R6–R3 tie; A better by R2, 1 versus 2. | S13/A8.2 |
| Q10 | A=`[1.5,2.5,3,4,5,21]`, B=`[2,2,3,4,5,21]` | Net 16 each; A better by 1.5 versus 2. Do not count integer finishing places or truncate. | S13/A8.1 |
| Q11 | A=`[1,2,3,4,5,21]`, B=`[5,4,3,2,1,21]`, C=`[2,1,3,4,5,21]` | Net 15 each and equal counting multisets; B better than C better than A. B separates at R5; remaining A/C tie continues to R2. | S13 nested A8.2 |
| Q12 | A and B have identical six awarded scores and identical valid memberships | Sporting comparison remains zero after A8; renaming/reinserting cannot create a sporting winner or automatic qualifying place. | S13/Q6 |
| Q13 | Same Qualification as Q07; add wildly different Quarterfinal, Semifinal and Final scores | Qualification order/totals/exclusions unchanged. A Final dependent result gets the same Qualification result as the independent Qualification calculation. | S13/S15 |
| Q14 | Same original Qualification population; request a display of only four finalists | Source Qualification remains over all entrants; penalty population and ranks do not shrink to four. | S01/S13 |
| Q15 | Qualification net `[1,2,3,4,5,6]` at six races; three extra Finals columns | Qualification still one exclusion, net 15; Finals have none. No second discard or cross-stage exclusion. | S03 |
| Q16 | Event root has thresholds; Qualification Series rule `[5,10]`, each Finals Series non-null empty rule | Explicit zero Finals exclusions; root rule does not leak into any stage. Also assert unspecified-Series legacy behavior in the compatibility suite. | S03 + per-Series contract |
| Q17 | 20 entrants, finish ranks 1 and 20, DNF and DSQ | Ordinary scores 1 and 20; DNF/DSQ 21 under the PDF's event-count interpretation. Run with 25 entrants → 26. | S01; Q7 applies to Finals |
| Q18 | Five completed Qualification races, then six | Qualification standings exist at five, but Finals progression is not eligible; at six eligibility becomes true. Empty future races and carried credits do not count toward six. | S06 |
| Q19 | Same complete evidence, windsurfing versus kite equipment | Same ordinary A8 outcome; no automatic switch to B8's replacement of A8. SwissTiming's B8 deletion for this Olympic cycle, reported by Axel on 21 December, confirms this expectation. | S13 |
| Q20 | Existing weighted A8 fixture with supplied discards and factor-zero/missing column | Preserve established once-weighted A8.1 and factor-zero exclusion; use this as shared-component regression, not a new Fortaleza factor setting. Do not add a general A8.2 factor-zero assertion. | compatibility |
| Q21 | Qualification spans Preliminary `[1,2,9]` and Elimination `[3,4,8]`; each configured to discard one | Exclude 9 and 8 in their own pools; combined net 10. Changing only Elimination's allowance to zero gives net 18 with only 9 excluded. Independent Qualification fallback respects the same configuration; no forced global [5,10] schedule. The separate cross-Series Marathon cap remains its existing follow-up. | ordinary discard authority |

## B. Progression, single-race ties and finishing bands

Suggested class: `FortalezaEliminationClassificationTest`.

Canonical completed stage inputs:

```
Quarterfinal order: q8, q10, q6, q9, q7
Semifinal order:    q10, q4, q8, q3, q5
```

| ID | Input | Required assertions | Source |
|---|---|---|---|
| P01 | Complete canonical Qualification | q1/q2 directly enter Final; q3/q4/q5 directly enter Semifinal; q6–q10 enter Quarterfinal; q11–q20 eliminated in Qualification order. | S04/S05 |
| P02 | Canonical Quarterfinal completes | q8/q10 advance; Semifinal members are q3,q4,q5,q8,q10; q6/q9/q7 form the three Quarterfinal non-advancers. | S09 |
| P03 | Canonical Semifinal completes | q10/q4 advance; Final members q1,q2,q10,q4; q8/q3/q5 form the three Semifinal non-advancers. | S10 |
| P04 | Quarterfinal q10=1; q6 and q8 tied 2nd/3rd (2.5 points each); q9=4, q7=5 | q6 better than q8 by Qualification; q10/q6 advance. q8 is best non-advancer. | S09/S15 |
| P05 | Single-race tie at advancement cutoff; source Qualification tied on net but resolved by Q05 or Q08 | Advance the competitor better after full Qualification A8, not raw net equality, name, or Quarterfinal raw finish timestamp. | S13/S15 |
| P06 | Semifinal q3=1; q8 and q10 tied 2nd/3rd; q4=4,q5=5. In Quarterfinal q10 was better than q8 | q8 advances with q3 because Qualification 8 beats 10. Previous-stage order must not resolve the tie. | S15 |
| P07 | Quarterfinal finishers q8,q10; q6/q7/q9 all equal DNF | Two finishers suffice; DNF group orders q6,q7,q9 by Qualification. Under literal scoring their points are 21, not 6. | S07/S15; Q4/Q7 |
| P08 | Quarterfinal attempt ends with only q8 finishing; other four DNF | Under S07's insufficient-finisher abandonment clause, neither advancing place is awarded from this attempt; resail. The two-finisher minimum is inferred from the two progression places. Closed result follows Qualification until a valid Quarterfinal completes. This is a race-management prerequisite, not an implemented automatic abandonment decision or a restriction on partial live scores. | S07/S16 |
| P09 | Semifinal has zero or one eligible finisher | Same resail requirement; retain last valid Quarterfinal fallback for a closed event. | S07/S17 |
| P10 | All Quarterfinal competitors tied with complete equal effective race results and sufficient valid finishers | Order all five by Qualification, consistently in every pair direction; no A8.1 across Qualification plus Quarterfinal. | S15 |
| P11 | Canonical stages; q1/q2 have no Quarterfinal/Semifinal score; q3–q5 have no Quarterfinal score | Absence due to direct promotion does not eliminate them or award DNS. Preserve the correct direct-entry bands. | S04/S08 |
| P12 | Canonical stages; q11 is absent from all Finals | Absence due to not qualifying does not earn a direct-entry protection. q11 remains worse than all top-ten competitors. | S05/S08 |
| P13 | Stage scores include very large penalties for a finalist/non-advancer | Finalists remain above Semifinal non-advancers; those remain above Quarterfinal non-advancers. Cross-stage numerical totals never reorder bands. | S08 |
| P14 | Actual stage assignment differs from the result-based entitlement | Preserve assignment input; do not have a comparator mutate membership. Surface the distinct evidence for resolution rather than silently generating assignments. | architecture/Q6 |
| P15 | Qualification 11–20 later receive unrelated/future score cells | Their Qualification elimination order is retained in this format; unrelated scopes do not change classification. | S05 |
| P16 | Live Quarterfinal, participants q6–q10; provisional orders `[8]`, `[10,8]`, `[7,6,10]`, `[9,8,7,10,6]`, `[]`, `[10,6]`; omitted competitors have no score | q1–q5 remain ahead of every participant. Defined scores order the active stage; missing participants follow in Qualification order. Empty snapshot restores Qualification; re-entry restores provisional ranking. q11–q20 remain last. Assert all 20 positions, all ordered pairs, missing cells and no fabricated penalties after every update. | S04/S08; agreed live behavior |
| P17 | Live Semifinal after Quarterfinal order `[8,10,6,9,7]`; participants q3,q4,q5,q8,q10; provisional orders `[10]`, `[4,10]`, `[8,3,5]`, `[5,10,4,8,3]`, `[]`, `[10,8]` | q1/q2 remain ahead of every Semifinalist; both Quarterfinal advancers stay ahead of q6/q9/q7 even with missing Semifinal scores. Empty snapshot restores Quarterfinal classification despite retained assignments; re-entry reactivates Semifinal. Assert the same full-field, pairwise and score contracts as P16. | S04/S08; agreed live behavior |

P16/P17 are implemented by
`liveQuarterfinalProtectsDirectEntrantsAsProvisionalScoresChange` and
`liveSemifinalProtectsDirectFinalistsAsProvisionalScoresChange` in
`FormulaKite2026TieSpecificationTest`. Each first checks registration without
scores, then the six snapshots above, through both absolute score corrections and
mocked tracking explicitly reporting live racing with no finishing/finished time.
The four executable cases cover 28 full-field snapshots. They test the scoring
boundary, not GPS ingestion or browser delivery; P08/P09 race-management validity
and post-finish penalties remain separate.

## C. Final wins and every tie step

Suggested classes: `FortalezaFinalRankingTest`, `ReverseRaceRankRuleTest`.

Each order below is a complete race order for A,B,C,D, unless a tied rank is
explicitly supplied. Complete-race tests create the score and winner evidence
from real race outcomes; rank-versus-score disagreement is separately tested
under open interpretation Q1.

| ID | Input | Required assertions | Source |
|---|---|---|---|
| F01 | Before Final race 1 | Credits A=1,B=1,C=0,D=0; raced wins all zero. Neither A nor B already has gold. Semifinal winner C has no extra Final win. | S11 |
| F02 | Race 1: `B,C,D,A` | Wins A1,B2,C0,D0; Final completes; order **B,A,C,D**. A takes silver despite finishing last, because its earned credit counts. | S11/S12/S14 |
| F03 | Race 1: `A,D,C,B` | Wins A2,B1,C0,D0; order **A,B,D,C**. D beats C by last race rank, not Qualification rank 4 versus 10 alone. | S12/S14 |
| F04 | Race 1: `C,D,B,A`; race 2 identical | Wins A1,B1,C2,D0; order **C,B,A,D**. D has fewer points than B/A but ranks worse because zero wins. | S12 |
| F05 | Race 1: `C,B,D,A`; race 2: `D,A,B,C`; race 3: `A,C,D,B` | Wins A2,B1,C1,D1; order **A,C,D,B**. Three-way silver/bronze/fourth tie resolved by latest Final ranks 2,3,4. | S12/S14 |
| F06 | Same first two races as F05, then `B,D,A,C` | Wins A1,B2,C1,D1; order **B,D,A,C**. A carried credit ties C/D's sailed wins, then last race ranks decide. | S11/S14 |
| F07 | Winner C twice; A ranks `[2,4]`, B ranks `[3,3]`, D ranks `[4,2]` | A/B have one credit each and equal six race points; **B better than A** by last rank 3 versus 4. A8.1 would choose A: assert it is not called, including nested Medal paths. Full order C,B,A,D. | S14 |
| F08 | R1=`C,B,D,A`; R2=`D,C,B,A`; R3: D first, B/C tied rank 2, A fourth | Wins A1,B1,C1,D2; full order **D,C,B,A**. B/C tie latest; C better at R2 (2 versus 3). Their tied R3 score is 2.5 each. | S14 |
| F09 | R1=`C,B,D,A`; R2/R3: D first, B/C tied rank 2, A fourth | Wins A1,B1,C1,D2; order **D,C,B,A**. B/C tie last two; C better at R1 (1 versus 2). | S14 |
| F10 | R1: C first, A/B tied rank 2, D fourth; R2: D first, A/B tied rank 2, C fourth; R3: D first,C second,A/B tied rank 3 | Wins A1,B1,C1,D2; order **D,C,A,B**. A/B tie in every Final; Qualification 1 beats 2. | S14 |
| F11 | Component tie: equal wins and all Final ranks; source Qualification total tied but A8 resolves it | Use full independent Qualification result. Do not directly compare Qualification totals or latest score. | S13/S14 |
| F12 | Component tie: equal wins; latest ranks tie; earlier rank differs; Qualification favors opposite competitor | Earlier Final rank decides before Qualification. Assert Qualification result need not be requested solely for this tie step. | S14 |
| F13 | Same as F08; synthetic carry column before/after sailed Final columns, or unrelated Quarterfinal race appended | Final reverse-rank scope excludes carry and other stages by identity. Outcome unchanged. | S11/S14 |
| F14 | Both below-target competitors have win counts 1 and 0; third competitor is gold winner | Competitor with 1 ranks better regardless of their point sums. Result does not depend on whether the compared pair contains the winner. | S12 |
| F15 | First two races of F05: `C,B,D,A`, then `D,A,B,C` | Total wins A1,B1,C1,D1; **Final is not complete**. Live order D,A,B,C, assuming racing will complete; no automatic fallback. Invalidation on abort invokes the Q2 working assumption. | S12/Q2; live behavior decided |
| F16 | Typed credit evidence reads the earned-win carry column | Exactly one credit for A/B, no separately generated duplicate; display changes do not alter wins, race count or tie vector. | S11 |
| F17 | C won Quarterfinal and Semifinal, then wins one Final race | C has exactly one Final win, not three; no premature gold. | S11/S12 |
| F18 | Completed Final F02 with spurious future F2/F3 score cells | Active race sequence ends after F1's target crossing; later cells cannot produce another winner or change silver. Report non-applicable input distinctly. | S12 |
| F19 | Correct F1 winner from B to C before any valid completed Final is accepted; then recompute | Old gold attainment disappears; credits unchanged; target status and order reevaluated in one fresh calculation. Compare with a fresh fixture built from corrected evidence. | S12 + correction contract |
| F20 | All specified Final/Qualification comparisons remain tied | Sporting tie remains unresolved; stable display order is never a medal-awarding rule. | S14/Q5/Q6 |

### Exhaustive ordinary Final paths

With one unique eligible winner per race and credits `(1,1,0,0)`, the complete
winner sequences are precisely these **16**:

```
A, B,
CA, CB, CC, DA, DB, DD,
CDA, CDB, CDC, CDD, DCA, DCB, DCC, DCD
```

For each prefix assert that a target was not reached earlier, that terminal gold
is its final letter, and that initial/raced/total wins are correct. Maximum three
races follows because after C and D each win once all four competitors have one
win. An abandoned attempt or a genuinely tied winner is outside this proof.

Expand every race to all 24 distinct full finishing permutations and stop at the
first target: **1,956 terminal complete Final histories** (12 ending after one
race, 216 after two, 1,728 after three), plus **85 nonterminal prefixes** including
empty. Assert unique gold, no duplicate/missing finalists, all medal orders,
reverse-rank/Qualification reasons and the three-race bound. Use a tiny independent
reference calculation from the specified vector key for these generated cases;
retain F02–F10 as literal hand-calculated oracles so the generated reference is
not the only source of expected results.

## D. Complete-event and incomplete-event oracles

Suggested class: `FortalezaCompleteLeaderboardReplayTest`.

All rows use the canonical 20 competitors and stage orders above. Every listed
order continues with `q11,q12,...,q20`. Assert all twenty ranks, stage membership,
exclusions, points/wins with units, completion state and decisive reasons.

| ID | Event condition | Exact first-ten order | Source |
|---|---|---|---|
| E01 | Quarterfinal not completed, event closed | q1,q2,q3,q4,q5,q6,q7,q8,q9,q10 | S16 |
| E02 | Quarterfinal completed, Semifinal not completed, event closed | q1,q2,q3,q4,q5,q8,q10,q6,q9,q7 | S17 |
| E03 | Semifinal completed, Final not started, event closed | q1,q2,q10,q4,q8,q3,q5,q6,q9,q7 | S18 |
| E04 | Final completed after F02 | q2,q1,q10,q4,q8,q3,q5,q6,q9,q7 | S08–S14 |
| E05 | Final completed after F04 | q10,q2,q1,q4,q8,q3,q5,q6,q9,q7 | S08–S14 |
| E06 | Final completed after F05 | q1,q10,q4,q2,q8,q3,q5,q6,q9,q7 | S08–S14 |
| E07 | Semifinal completed; one Final race `C,D,B,A`; abort and remove/invalidate Final results | **Working Q2 assumption:** same as E03, not provisional C/B/A/D order. Residual carry cells and Final assignments must not keep the Final active. | S18/Q2 |
| E08 | Semifinal completed; Final C then D win, no target; abort and remove/invalidate Final results | **Working Q2 assumption:** same as E03. No remaining Final win, rank or cache contribution; both manual and tracked source paths covered. | S18/Q2 |
| E09 | Final race `C,D,B,A` still valid and racing is expected to continue | Provisional first-ten q10,q2,q1,q4,q8,q3,q5,q6,q9,q7; no gold established. Merely lacking a winner does not change classification to E07; removing/invalidating Final results does. | user-decided live behavior |
| E10 | Quarterfinal abandoned; resail completes canonical result; Semifinal later abandoned | E01 before resail completion, E02 after. No duplicated Quarterfinal scores, wins or competitors. | S07/S16/S17 |
| E11 | Future Final memberships and scores populated, request Qualification-only race prefix | Qualification order q1–q20; no future fleet, credit or completion leakage. | scope/replay |
| E12 | Final completed, view earlier Quarterfinal/Semifinal prefix | Its corresponding E02/E03 stage classification; never use Final completion from a later prefix. Closed/provisional interpretation must be explicit. | scope/replay |

## E. Missing results, source interpretations and difficult scoring inputs

Suggested class: `FortalezaEvidenceAndInterpretationTest`.

These probes prevent an implementation choice becoming a hidden sporting rule.
Convert the selected expectations into ordinary enabled tests when confirmed;
record unselected alternatives in the specification rather than leaving a large
permanently disabled test suite.

| ID | Input / question | Expected distinction |
|---|---|---|
| U01 | Two equal-win finalists: A finishes 2nd, score corrected to 3.5; B finishes 3rd, corrected score 2.5 | Raw finishing-rank reading prefers A; score reading prefers B; effective corrected sporting-rank reading needs the adjudicated classification. Q1 must specify the expected provider. |
| U02 | A awarded 0.5 redress points without finishing first; B finishes first, score 1 | Score-minimum win recognition would award A; finishing/effective-result recognition may award B. Never infer the answer from the old `isWin` implementation. |
| U03 | Two finalists tied at finish for first, both credited beforehand | A7 gives 1.5 each; does each receive a win and reach two? Q5 must determine medal handling. Never choose by sail number. |
| U04 | Quarterfinal one eligible finisher plus a boat physically finishing but later DSQ | Resail eligibility depends on Q4. Exercise status transition/correction as well as initial input. |
| U05 | All Final competitors DNF; or only one finishes | Quarterfinal's two-progression-place minimum is not automatically Final policy. Zero/no-unique-win behavior needs Q4/Q5. |
| U06 | Partial Final, C then D win; compare valid results with removed/invalidated Final results | Live wins/ranks is decided; E08 fallback is the working assumption after invalidation. No new closed-event flag inferred from empty F3. |
| U07 | One competitor's cell missing in a declared completed stage; other has DNF score | Missing is not zero, DNF, a win, a direct promotion, or a genuine equal rank. Expose incomplete evidence; no fabricated final medal/advancement decision. |
| U08 | Multiple final-race penalty codes with equal assigned points | Confirm sporting rank/equality policy for codes from applicable instructions. Do not import the dinghy-only results-mark priority on PDF p. 5 into #6218. |
| U09 | Indistinguishable Qualification result at ranks 2/3, 5/6 or 10/11 | No stable-name choice of credit or stage; existing explicit membership/result decision is required. |
| U10 | Finals DNF with event count 20, stage count 4/5 | Literal S01 gives 21; alternate sailing-instruction population gives 5/6. Confirm Q7 and assert exact points separately from tied-rank outcome. |
| U11 | Nine or fewer entrants, fewer than six completed Qualification races, or split Qualification fleets | Do not silently extrapolate 5/5/4 stage populations or waive six-race eligibility. Exercise actual ordinary event settings; these are generic edge cases, not an identified Fortaleza-specific variation. |
| U12 | Correction supplied today, replaying an earlier race prefix/time | Assert the application's documented correction-time semantics. A historical prefix is not automatically a historical database revision. |

## F. Integration, extension and compatibility requirements

Suggested class: `FortalezaScoringIntegrationTest`, plus existing suites.

| ID | Test setup | Required assertion |
|---|---|---|
| I01 | Every E01–E06 fixture through actual `RegattaLeaderboardImpl` | All scores, discards, memberships, twenty-row order and reasons asserted; expected ranking never fed into construction. |
| I02 | Same applicable fixtures through actual `FlexibleLeaderboardImpl` with explicit column-group bindings | Same sporting outputs and stage/carry isolation, assertions enabled; no fake Regatta or source-only mock substitutes. |
| I03 | Original/reverse competitor insertion; shuffled insertion with fixed seeds; changed display names | Resolved sporting outputs identical; unresolved ties remain unresolved even if displayed order changes. |
| I04 | All ordered pairs and all triples in canonical complete-event snapshots | Self comparison zero; reversed signs; transitivity for these complete exact inputs. Do not claim this proves global legacy floating-point transitivity. |
| I05 | Spy Qualification resolver over Final ties and direct-entry/credit calculation | One source result per calculation when needed; no repeated per-pair full sort; new calculation after changed evidence. Policy resolution alone performs zero evaluations. |
| I06 | External OSGi bundle implements a custom result-fallback/rank rule | Imports only public APIs, composes built-ins, executes in production comparator in both directions; no central algorithm-enum edit or package-private cast. |
| I07 | Result A depends on B and B on A; self dependency | Fail with an explicit dependency-cycle result/error before recursion/deadlock, not an arbitrary sporting tie. |
| I08 | Partial evidence and first non-zero rule | Preserve short-circuit/exception propagation; a failed dependency cannot masquerade as zero/equal. |
| I09 | Authoritative fleet result stops legacy preparation early | Original rule remains first; no new rule consumes incomplete evidence. Preserve the existing extension regression exactly. |
| I10 | New recipe with future uncompleted stage assignments and ordered fleet conflicts | Scope/validity excludes future influence, or binding detects incompatibility. Never silently preempt E01–E03 with future fleet order. |
| I11 | Semifinal/Final labels renamed, translated, displayed in unexpected lexical order | Stable binding and declared race chronology prevail. Reverse comparison aligns columns by identity, not filtered-list position. |
| I12 | One competitor lacks latest Final score while the other lacks an earlier score | Missing evidence must not cause comparison of different race identities as though the same last race. |
| I13 | Penalty/score correction/race-log event causes a new calculation | Ranking, credit/win provenance, completion and explanation agree; explicit awarded correction retains established precedence. |
| I14 | Race abort/resail or late score correction during overlapping recalculations | Newer accepted result cannot be undone by older completion. If new synchronization is involved, use deterministic latches and the mandatory lock-order review. |
| I15 | Serialization, persistence, replication, restart, import/export | Recreated result bindings, source populations, discard rules, carry cells and valid-result state produce identical sporting outcomes. No shared mutable runtime policy state is persisted. |
| I16 | `/sailingserver/api/v1/regattas` and leaderboard REST | Existing names/fields/legacy projections retained; new configuration/metric semantics available as designed; actual `uncorrectedTotalPoints` computed only when explicitly requested. |
| I17 | Existing scheme selection in both administration frontends and LeaderboardPanel | Same preset/settings; English/German labels; explanation names the deciding Final race or independent Qualification result; points versus wins clear. New editable Series promotion properties are deferred. |
| I18 | Existing production and synthetic regression suites | All 28 presets, complete leaderboard replays, real flexible inputs, HighPoint/Extreme Sailing Series, head-to-head, overall/nested scoring, penalties/logs/discards and historical carries unchanged. |
| I19 | Existing specialized LowPoint subclass without explicit composition opt-in | Legacy comparator path retained. Existing protected/public comparator hooks and construction-time virtual-access contracts unchanged. |
| I20 | Weighted A8.1, A8.2-only nested Medal cases, accepted Kiel epsilons, #1024/#5147 cases | Preserve established contracts and known skips with reasons. Do not recast a legacy characterization as the new format's sporting rule or silently expand unresolved factor-zero semantics. |
| I21 | F02 through actual race-column, leg-column and total display/data-transfer paths | Final race cells A4,B1,C2,D3; finish-leg ranks A4,B1,C2,D3; earned-win carry cells A1,B1,C0,D0; totals A1,B2,C0,D0. Overall Final order B,A,C,D. Only contributions to the total map scores to wins; race scores remain visible as in historical Kite. Qualification still shows ordinary scores/discards. Repeat intermediate leg ranks to verify they remain race ranks. |

## G. Reduced-points dinghy review addendum

These are implemented companion-preset tests, separate from the 103 named
Olympic requirements above. `ReducedPointsDinghyScoringTest` executes **204
passing cases** across direct Finals A8, subtotal-then-A8 and Finals A8.2-only,
with flagged/unflagged regattas and flexible leaderboards where applicable.
Review [the contract](../REDUCED_POINTS_DINGHY.md) and specification §6 first.

| Review focus | Named test entry points |
|---|---|
| Three distinct policies and overall-total precedence | `threeWayExampleDistinguishesEveryPolicy`, `overallTotalPrecedesEveryFinalsTieRule` |
| Finals scope before independent Qualification | `finalsA82PrecedesBetterQualificationA81`, `exhaustedFinalsUseIndependentQualificationTotalBeforeBestRace`, `carryIsNotRecomputedAndCannotEnterFinalsA81` |
| Source-policy independence, all six combinations | `qualificationRemainsFullA8EvenForFinalsA82Variant`, `qualificationPolicyIsIndependentOfAllThreeFinalsPolicies` |
| Authoritative Qualification discards and factors | `qualificationAndNonFinalistsKeepConfiguredDiscards`, `qualificationA82IncludesDiscardedRaceWhenCountingScoresTie`, `qualificationSpansStructuralSeriesWithoutFlatteningTheirDiscardPools`, `implicitFinalFactorsAreOneAndQualificationFactorsRemainAuthoritative` |
| Registration/carry activation and missing-score protection | `unsailedAndCarryOnlyAndOneFinalViews`, `partialScoresDoNotMoveUnscoredAssignedFinalistBelowNonFinalists`, `missingFinalsRemainAttachedToTheirRaceColumns` |
| Manual/tracked live changes, historical time and penalties | `liveSecondFinalChangesDisappearsAndReenters` |
| Selected scopes and fresh calculations after corrections | `prefixIgnoresFutureFinalsAndCorrectionsRecalculate`, `qualificationOnlyPrefixIgnoresCarryAndFutureAssignments` |
| Kiel's literal integer-score pairs | `kielWomenWithoutCarryEpsilon`, `kielMenWithoutSecondFinalEpsilon` |
| Display, invalid setup and serialized identities | `viewerKeepsOrdinaryPointsAndCarryCells`, `contradictoryFinalSettingsAreRejected`, `serializationRetainsVariantAndRebuildsPolicy` |
| Exhausted sporting evidence reaches display fallback | `qualificationWithIdenticalSportingEvidenceReachesStableDisplayOrder` |

The complete-field checks verify all ordered competitor pairs. The named Kiel cases
are synthetic six-competitor regressions. Separate 22 December complete captured-score
replays now preserve all 142 Skiff placings with the paired preset/offset migrations,
in snapshot and reverse competitor registration order. Those final-view replays do
not establish class-specific Qualification applicability or reconstructed incomplete-
event orders; those remain to be checked before deployment.
All six runtime combinations pass, but only the three full-A8 Qualification
combinations have new persisted selector identities. Browser/admin and actual
database restart/replication remain integration follow-ups.

At the 21 December checkpoint, the associated 196 existing regressions also pass, including the resolver's
four concurrency/recursion/retry cases after the conditional-local style update:
**400 total, no errors or skips; zero Eclipse workspace errors/warnings**.

## H. Qualification-demand regressions — 22 December

`LazyQualificationRankingTest` adds six demand-boundary cases using actual nested
Qualification comparison callbacks. Known decisive finalists at 200/800 competitors,
repeated updates, unrelated earlier-stage/Final ties and assigned finalists with
missing individual scores do not request Qualification ranking. Actual fallback
requests and reuses it; corrections create new calculation evidence; complete-field
sporting order remains unchanged. Four initial cases fail on preserved `d5c63a71d09`
binaries and pass after the change. Score-cell reads remain eager and are not what
these counters measure.

The final **436-test, 14-class campaign** passes without failures/skips, with zero
Eclipse errors/warnings and clean Javadoc/doclint. It includes all 204 dinghy cases,
38 Olympic specification cases and four dependent-result lifecycle/concurrency
regressions. See [performance and provenance](../INDEPENDENT_RANKING_PERFORMANCE.md).

## Acceptance workflow

Run targeted new specification suites first, then all relevant existing suites
with assertions (`-ea`) and complete-field assertions. Check Eclipse workspace
warnings and errors, touched API/Javadoc, serialization/OSGi compatibility, and
whitespace. Fix semantic failures before extending timing work. Report new versus
historical test counts and all unresolved Q-decisions explicitly. Controlled CPU
measurement needs a separately agreed quiet interval; this matrix does not grant
one and does not add the deferred per-competitor cache.
