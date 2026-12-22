# Sporting specification and decisions

References below use **printed PDF page numbers**. Clause IDs are local identifiers
for otherwise unnumbered bullets; they are not invented World Sailing rule numbers.
“Better Qualification rank” means a smaller rank number after the full
Qualification scoring/tie procedure, not fewer unprocessed Qualification points.

## 1. Source-to-requirement ledger

| ID | Source | Retained requirement |
|---|---|---|
| S01 | pp. 2–3, general race scoring | Low points: 1 for first, 2 for second, etc.; failure to finish/disqualification gets event entry count plus one. |
| S02 | p. 3, Qualification | Twelve scheduled fleet races; combination of course/slalom racing. |
| S03 | p. 3, Qualification, revised discard bullet | One excluded race after completion of race **5**; two after race **10**. Red deleted alternatives are 4 and 11. |
| S04 | p. 3, Qualification | Top ten progress: ranks 1–2 directly to Final; 3–5 directly to Semifinal; 6–10 to Quarterfinal. |
| S05 | p. 3, Qualification | Ranks 11 and lower are eliminated and retain Qualification order. |
| S06 | p. 3, Qualification, revised minimum bullet | At least six completed Qualification races before progressing to Finals. Retained wording applies to both windsurfing and kite. |
| S07 | p. 3, Finals, revised abandonment bullet | If too few boats finish to determine progression places to the next phase, abandon and resail. Retained wording is broader than “all boats do not finish.” |
| S08 | p. 3, Finals classification | Later-stage competitors rank better than earlier-stage eliminated competitors. Direct promotion is not non-participation/elimination. |
| S09 | p. 3, Quarterfinal | Five entrants, one race, top two to Semifinal; other three overall 8–10 by Quarterfinal result. |
| S10 | p. 3, Semifinal | Qualification 3–5 plus Quarterfinal top two: five entrants, one race, top two to Final; others overall 5–7 by Semifinal result. |
| S11 | pp. 3–4, Final | Four entrants; Qualification 1 and 2 each begin with one earned win, Semifinal qualifiers with zero. |
| S12 | p. 4, Final | First to two wins is gold medallist; other medals by number of wins, then last Final race rank. Maximum three Final races. |
| S13 | p. 4, Qualification tie bullet; SwissTiming clarification reported by Axel on 21 December 2026 | Ordinary Racing Rules of Sailing A8, without B8's replacement. SwissTiming confirms RRS B8 is deleted for at least this Olympic cycle, resolving Jakub Lank's meeting comment. |
| S14 | p. 4, Final tie bullet | Equal wins: better **rank** in last Final race, then next-to-last and so on; if still tied, better Qualification rank. “Lower score” is deleted. |
| S15 | p. 4, Quarterfinal/Semifinal tie bullet | Any tie goes to better Qualification rank. No fallback to the previous elimination stage. |
| S16 | p. 4, Quarterfinal incomplete | Overall result is Qualification rank. |
| S17 | p. 4, Quarterfinal complete/Semifinal incomplete | Overall 1–5 and 11 onwards follow Qualification; 6–10 follow all five Quarterfinal results. |
| S18 | p. 4, Semifinal complete/Final incomplete | Overall 1–2 and 11 onwards follow Qualification; 3–7 follow all five Semifinal results; 8–10 follow Quarterfinal non-advancers. Green corrections replace 3–5/6–10. |

The original issue's 3–4/5–10 progression hunch is superseded by S04/S09/S10.
The retained earned/raced wording supports counting the two initial win credits
for silver/bronze as well as for reaching gold; do not discard them after a winner
appears. Retain separate credit/raced-win provenance in the implementation.

## 2. Qualification

Let `Q` be the ordered, applicable Qualification races at the requested result
cutoff; `n` is the number completed, not the number of defined columns, competitors'
non-null cells, or race-log attempts. The discard allowance is:

```
d(n) = 0 for n < 5; 1 for 5 <= n < 10; 2 for n >= 10.
```

This preset schedules at most twelve; defining additional empty columns does not
alter `n`. Existing non-excludable penalty rules constrain the actual exclusions.
Use the event's score production/correction/penalty pipeline and authoritative
discard decisions. A scored DNF is a score in a completed race; an absent data cell
is not automatically DNF or zero. Abandoned attempts do not contribute.

**Implementation authority clarified by Axel:** model these allowances through
the usual discard configuration, not hard-coded discard logic in the new scheme.
The PDF's [5,10] schedule is the configuration for its specification fixtures.
Qualification may have separate Preliminary and Elimination discard pools. The
existing open cross-Series discard-bracket problem remains separate: for example,
an interjected Marathon Series with two races of which at most one is excludable.
An independent Qualification result must honor the configured pools/constraints;
it must not flatten them into one allowance merely because they share a result.

For complete finite evidence, sporting comparison is lexicographic:

1. Smaller net Qualification point total.
2. **A8.1:** sort each competitor's counting Qualification scores from best to
   worst; compare the sequences at the first difference. Use no excluded scores.
3. **A8.2:** compare Qualification scores in reverse race order, including
   excluded scores; continue until a difference or exhaustion.
4. If still equal, retain an unresolved sporting tie. Stable display order can
   arrange rows, but cannot manufacture a Qualification entitlement or win credit.

Fractional scores remain fractional; “most firsts, most seconds” is insufficient
as an implementation of arbitrary corrected/redress score vectors. Scope, score
weighting and supplied exclusions must match the established A8 contracts. This
preset uses factor 1 for sailed races. General legacy factor-zero A8.2 behavior is
not decided here. No automatic Appendix B substitution based on equipment type.

**Clarification, 21 December 2026:** Axel reports feedback from SwissTiming,
Jakub Lank's employer: **RRS B8 is deleted, at least for this Olympic cycle**.
This resolves the windsurfing Qualification tie-rule question in favor of the
ordinary A8 procedure above. The source of this clarification is Axel's report
of SwissTiming's response; the PDF's green A8 insertion alone had not established
the deletion. Preserve that cycle-specific scope when reusing this preset.

Qualification is an **independent result over its original population**, with its
own columns and configured discard pools. Restricting the display to four finalists must not
recompute it over four entrants or include Quarterfinal/Semifinal/Final scores.
Persisted replay semantics must state which Qualification cutoff is referenced;
a Final historical replay must not accidentally read a later Qualification view.

## 3. Elimination stages and Final

### Quarterfinal and Semifinal

Within either single-race stage, compare its effective sporting race result,
including penalties/corrections; ties use independent Qualification rank.
Qualification net points, raw Qualification last-race scores, previous elimination
stage rank, sail number and insertion order are not additional tie criteria.

Derive ranking-relevant advancement from each stage's completed result and the
direct-promotion bindings. Existing race assignments remain the membership input;
this proposal does not make the ranking rule create race assignments.

For the first implementation, keep the promotion numbers and stage connections
hard-coded in the scoring scheme: 6–10 to Quarterfinal; 3–5 plus Quarterfinal top
two to Semifinal; 1–2 plus Semifinal top two to Final. An editable Series property
is a possible later improvement, not part of the immediate requirement.

For live standings, assume racing will complete and use available provisional
scores: q1–q5 remain better than all Quarterfinal participants, and q1/q2 remain
better than all Semifinalists. Both Quarterfinal advancers belong to an active
Semifinal even when their individual scores are missing. Within an active stage,
defined scores precede missing scores; remaining equal evidence uses Qualification.
Registration alone does not activate the stage. Removing all its applicable
scores restores the preceding-stage classification; re-entry recalculates it.
[Test cases P16/P17](TEST_MATRIX.md) verify these evolving scoring snapshots.

Do not treat a not-yet-entered stage score as elimination when a competitor was
directly promoted. Conversely, entering a score in a future column is not itself
evidence that its stage has completed. S07 requires abandonment/resailing when
too few boats finish to determine progression places. The minimum of two finishers
is inferred from the two progression places: an insufficient-finisher attempt
awards neither place, rather than filling a vacant place with a DNF tie-break.
This race-management prerequisite is distinct from a live snapshot with only one
available score and is not automatically enforced by the scorer. The exact
treatment of post-finish penalties is question Q4 below.

### Final: metrics and order

For finalist `c`, at the selected Final prefix:

```
credit(c) = 1 for Qualification rank 1 or 2; otherwise 0
racedWins(c) = wins in applicable, non-abandoned Final races
wins(c) = credit(c) + racedWins(c)
```

Quarterfinal and Semifinal victories do not count as Final wins. Credits are not
sailed races, points, discard inputs, or entries in the Final tie vector. A typed
runtime credit is read from the **earned-win carry column** and must not be
counted again as a separately generated award. The prescribed ordinary entries
are 1,1,0,0 for the four finalists; preserve existing explicit-correction semantics.
Axel confirms that these earned wins continue to be entered **manually**, as in
the existing formats. Automatic carry assignment is not required.

Preserve the historical Kite display convention: **race columns show ordinary
rank/score; their leg columns show rank within the race**. Only the race's
contribution to the Final sum is mapped to wins (ordinarily 1/0). Two non-winners
therefore keep their distinct race scores visible, and the full race classification
remains available for reverse-race-rank tie-breaking. Qualification continues to
display its ordinary scores/discards. The carry column displays earned wins and
the Final sum displays accumulated wins. This follows Axel's 20 December display
decision and supersedes the earlier proposal to show wins in individual race cells.

For a completed Final, determine gold by the earliest valid race prefix at which
a competitor reaches two wins. Stop the valid Final sequence there. For the
remaining finalists compare:

1. More total wins, including initial credits.
2. Better sporting rank in the latest applicable Final race.
3. Better sporting rank in each preceding Final race, in reverse sequence order.
4. Better independent Qualification rank.
5. Unresolved sporting tie if all specified criteria still tie.

On ordinary valid inputs with a unique race winner and no post-completion races,
gold also has the unique largest win count, so the entire Final can use the key
`(-wins, reverseRaceRanks, qualificationRank)`. The implementation must still
represent first-to-target completion explicitly rather than assume arbitrary
historical extra columns can safely be counted.

There is **no** accumulated Final points criterion, Final A8.1, carry-column
tie-break, or Quarterfinal/Semifinal fallback in this sequence. Even when comparing
two non-gold competitors both below two wins, 1 win is better than 0 wins. This is
a decisive difference from `LOW_POINT_FIRST_TO_WIN_TWO_RACES`.

“Sporting rank” preserves equality; never take an index in a stable display-sorted
list and thereby resolve a tie before S14 can continue. Whether a corrected score
changes that rank or wins requires Q1 below. Sharing the reverse-chronology
algorithm with A8.2 is reasonable; substituting point scores for ranks is not
justified by the revised text.

## 4. Overall classification and incomplete Finals

The following are **ordered result bands**, not point totals added across stages:

| Latest completed stage when the event result is closed | Ordered bands |
|---|---|
| Qualification / Quarterfinal incomplete | All competitors in Qualification order |
| Quarterfinal, Semifinal incomplete | Qualification 1–5; all five Quarterfinal competitors in Quarterfinal order; Qualification 11 onwards |
| Semifinal, Final incomplete | Qualification 1–2; all five Semifinal competitors in Semifinal order; three Quarterfinal non-advancers in Quarterfinal order; Qualification 11 onwards |
| Final | Four finalists in Final order; three Semifinal non-advancers in Semifinal order; three Quarterfinal non-advancers in Quarterfinal order; Qualification 11 onwards |

Every competitor occurs once. A stage's two advancing competitors disappear from
that stage's eliminated band. Band offsets change when a later stage is not
completed: a Quarterfinal third becomes overall 8th when Semifinal is completed,
but remains the third of ranks 6–10 if Semifinal never completes.

The **working S18 interpretation**, supported by Axel's stated guess, uses
Semifinal fallback if one or two Final races were sailed but nobody reached two
wins before further racing is abandoned. This remains a sporting assumption.

**Live behavior is decided:** provisional standings assume the regatta will be
completed eventually and use the valid Final results already available, with
the wins/reverse-rank/Qualification hierarchy. Lack of a two-win winner does not
activate fallback during live racing. Axel suggests removing/invalidating the
aborted Final's results so Semifinal-based ranking follows naturally. Prefer
that existing result-validity mechanism over introducing a new event-closure
state. The actual invalidation operation must be checked during implementation.
Residual carry cells, Final assignments or cached ranks must not keep an
invalidated Final active or continue to contribute wins/tie-break evidence.

The status of a race and the completion of a first-to-two Final are different.
One completed Final race can complete the Final if a credited competitor wins;
two completed Final races can leave it incomplete if the two uncredited
competitors win once each. Never infer event closure from lack of additional data.

## 5. Questions to settle before normative implementation assertions

These are localized decisions, not reasons to postpone the unambiguous components.

| ID | Question | Recommended interpretation / discriminating test |
|---|---|---|
| Q1 | Is “rank” in S14 the corrected sporting race rank, rather than raw finishing position or corrected point score? What constitutes a win after redress/penalty? | Use the effective sporting race classification, retaining true ties and penalties. A competitor crossing second but awarded 1.5 points must not silently become a winner solely because their displayed score is smallest. Confirm against final event instructions. Test score/rank disagreements explicitly. |
| Q2 | Does “Final not completed” include a stopped Final with one/two completed races but no two-win winner? | Working assumption following Axel's guess: yes, use Qualification 1–2 and Semifinal order for 3–7. Prefer removing/invalidating the aborted Final results to invoke that fallback; final sporting confirmation remains open. |
| Q3 | How should a running Final be displayed before a winner? | Resolved by Axel: assume the regatta will complete; use provisional wins → reverse Final ranks → Qualification. An unfinished live Final is not an aborted/invalidated Final. Check existing result invalidation for the latter; no new closure-state requirement. |
| Q4 | Which finishers count for S07, especially DSQ/RET after finishing? Does the clause apply to a Final race with no unique eligible winner? | Count competitors eligible for the progressing places; fewer than two requires resailing Quarterfinal/Semifinal. Preserve status evidence. A Final has no next phase, so do not invent a two-finisher minimum there. |
| Q5 | What if the race win is genuinely tied, or multiple competitors reach two in the same race? | A7 gives equal race scores/prizes, but the PDF does not assign win credits or break simultaneous target attainment. Keep the sporting ambiguity visible; never let stable row order choose the gold medallist. |
| Q6 | What if Qualification remains tied at a direct-entry/top-ten cutoff after full A8? | Preserve unresolved tie and consume the existing assignment/result decision. No automatic draw, name-based promotion or assumed extra race. |
| Q7 | What penalty population applies in elimination races, and are any Finals scores excludable? | Literal general clause gives event-entry-count + 1 (21 for a 20-entry event), not five-race-fleet + 1. No Finals discards are specified; use explicit zero allowance. SwissTiming's reported B8 deletion removes its A5.4 as an alternative authority for this cycle. Confirm remaining event provisions, including Appendix F's kiteboarding penalty rules. |
| Q8 | Venue context, clarified after Axel asked what is special about Fortaleza | The original Olympic-format PDF did not establish a Fortaleza-specific variation. Its fixtures retain 12 / [5,10] / minimum 6 and no hard-coded entry-count limit. The subsequently supplied Fortaleza Sailing Instructions draft introduces differences requiring reconciliation; see §6. |

In addition, historical replay must distinguish “scores known at the requested
time” from “today's corrected result for an earlier race prefix.” Preserve the
existing application's correction-time contract, and document it in tests; do
not claim that a date alone supplies a historical revision audit.

## 6. 21 December draft and dinghy review addendum

The newly supplied `Fortaleza_2027_-_Sailing_Instructions_V1_TH_CA.docx`
provides draft evidence alongside the original Olympic-format PDF. Its SI16.2
explicitly deletes B8, independently supporting the reported SwissTiming
clarification in S13. Its windsurfing/kite previous-common-stage fallback differs
from S14/S15's independent Qualification fallback and remains to reconcile.
Do not treat the Olympic preset as a confirmed implementation of the entire new
Fortaleza draft merely because its B8 treatment agrees.

For dinghies, SI6.5.5 defines reduced Qualification carry plus F1 plus F2;
SI6.5.6 applies A8 to F1/F2. Axel is seeking clarification whether that means
direct A8 or comparing F1+F2 first. The retained earlier format proposal instead
uses A8.2-only Finals ties. Three implemented alternatives expose those choices:

| Equal carry-inclusive total | Subsequent decisions |
|---|---|
| Direct Finals A8 | Finals A8.1 → Finals A8.2 → independent Qualification |
| Finals subtotal first | F1+F2 subtotal → Finals A8.1 → Finals A8.2 → independent Qualification |
| Finals A8.2 only | F2 → F1 → independent Qualification |

Carry points contribute only to the overall total, never to the subsequent
Finals evidence. [The dinghy contract](../REDUCED_POINTS_DINGHY.md) specifies
structural setup, live activation and literal discriminators. These alternatives
are implemented and tested; no authoritative Fortaleza choice is asserted.

Qualification is a separate policy axis. Full A8 and A8.2-only runtime
compositions preserve the original source population, total points, factors and
discard pools, and exclude terminal display ordering. All six combinations are
tested. The three factory presets select **full A8 Qualification**; a Finals
A8.2-only identity does not change Qualification. Possible Palma/Hyères
A8.2-only instructions would require appropriate persisted identities or the
future Series/Regatta policy setting, using the same implementation classes.
Sailti's reported historical practice is preparedness context, not confirmation
of those events' rules. The Olympic preset's existing S13 policy is unchanged.

Kiel uses the **direct Finals A8** repair independently of the Fortaleza reply.
Integer-score pair regressions preserve the accepted Women's/Men's Skiff tie
orders after removing the two confirmed artificial offsets. The 22 December fresh
local/public comparison and complete corrected-score migration replays now preserve
all 142 Skiff placings with direct Finals A8 and those offset removals. Reconstructed
incomplete-event views, class-specific Qualification applicability and candidate
migration acceptance remain open. Some
retained split-fleet wording specifies A8.2-only Qualification. The planned
migration pairs scheme selection and offset removal before candidate startup
after review/merge/downstream release, alongside Vilamoura; it is not a live edit.
