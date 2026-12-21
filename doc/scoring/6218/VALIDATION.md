# Proposal validation — 19 December 2026

Subsequent Java verification is recorded in the historical
[TIE_TEST_CHECKPOINT.md](TIE_TEST_CHECKPOINT.md) and the maintained
[IMPLEMENTATION_CHECKPOINT.md](IMPLEMENTATION_CHECKPOINT.md), including the
21 December evolving Quarterfinal/Semifinal tests and 38-case Java result.
The results below remain the independent arithmetic validation of the original
proposal, rather than production implementation acceptance.

`python3 validate-proposal-examples.py` passed. The script is a small independent
arithmetic/fixture check; it does not import, implement or validate the production
Sailing Analytics scoring integration.

Checked:

- Nine Qualification race-count/discard-total boundaries.
- Six equal-total Qualification pair examples, fractional A8 included.
- Nested Qualification triple: B better than C better than A.
- Nine literal Final examples, including reverse-race rank and Qualification ties.
- Six complete 20-competitor classification examples, including population
  uniqueness, exact first-ten order and unchanged ranks 11–20.
- All 16 ordinary terminal winner sequences.
- Full finishing-order enumeration: 12 one-race, 216 two-race and 1,728 three-race
  histories = **1,956 terminal histories**, plus **85 nonterminal prefixes**.
- Proposed provisional order after one uncredited competitor wins.
- User-decided live order after the first two F05 races: D,A,B,C.
- Separate Preliminary/Elimination discard allowances (Q21): totals 10 and 18.
- Win-cell/finish-leg-rank/carry-total numerical example (I21).

Machine-readable result: `example-validation.json`. Conditional sporting
interpretations are not resolved by this arithmetic check. No Java tests,
workspace build or performance measurements were run for the proposal.
