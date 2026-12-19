"""Check proposal arithmetic and enumeration; this does not test Sailing Analytics."""

import itertools
import json
from collections import Counter
from pathlib import Path


def qualification_key(scores):
    allowance = (len(scores) >= 5) + (len(scores) >= 10)
    ordered = sorted(scores)
    counting = ordered[:len(ordered) - allowance] if allowance else ordered
    return (sum(counting), tuple(counting), tuple(reversed(scores)))


prefixes = [0, 1, 4, 5, 6, 9, 10, 11, 12]
expected_totals = [0, 1, 10, 10, 15, 36, 36, 45, 55]
assert [qualification_key(list(range(1, n + 1)))[0] for n in prefixes] == expected_totals
assert sum([1, 2, 3, 4, 20, 21]) - 20 == 31
assert sum([1, 2, 3, 4, 20, 21]) - 21 == 30
assert (sum([1, 2, 9]) - 9) + (sum([3, 4, 8]) - 8) == 10
assert (sum([1, 2, 9]) - 9) + sum([3, 4, 8]) == 18

qualification_cases = [
    ("Q05", [1, 3, 3, 3, 4, 20], [2, 2, 2, 4, 4, 19], 14, "A"),
    ("Q06", [1, 2, 5, 6, 7, 20], [1, 3, 4, 6, 7, 19], 21, "A"),
    ("Q07", [1, 2, 3, 4, 5, 20], [5, 4, 3, 2, 1, 21], 15, "A"),
    ("Q08", [1, 2, 3, 4, 5, 21], [1, 2, 3, 5, 4, 21], 15, "B"),
    ("Q09", [2, 1, 3, 4, 5, 21], [1, 2, 3, 4, 5, 21], 15, "A"),
    ("Q10", [1.5, 2.5, 3, 4, 5, 21], [2, 2, 3, 4, 5, 21], 16, "A"),
]
for name, a, b, total, better in qualification_cases:
    assert qualification_key(a)[0] == qualification_key(b)[0] == total, name
    actual = "A" if qualification_key(a) < qualification_key(b) else "B"
    assert actual == better, (name, actual)
triple = {"A": [1, 2, 3, 4, 5, 21], "B": [5, 4, 3, 2, 1, 21], "C": [2, 1, 3, 4, 5, 21]}
assert sorted(triple, key=lambda c: qualification_key(triple[c])) == list("BCA")

competitors = "ABCD"
credits = dict(zip(competitors, [1, 1, 0, 0]))
qualification_rank = dict(zip(competitors, [1, 2, 10, 4]))


def ranks(order):
    return {c: order.index(c) + 1 for c in competitors}


def final_order(race_ranks, winners):
    wins = Counter(winners)
    return sorted(competitors, key=lambda c: (
        -(credits[c] + wins[c]),
        tuple(r[c] for r in reversed(race_ranks)),
        qualification_rank[c],
    ))


final_cases = [
    ("F02", [ranks("BCDA")], "B", "BACD"),
    ("F03", [ranks("ADCB")], "A", "ABDC"),
    ("F04", [ranks("CDBA"), ranks("CDBA")], "CC", "CBAD"),
    ("F05", [ranks("CBDA"), ranks("DABC"), ranks("ACDB")], "CDA", "ACDB"),
    ("F06", [ranks("CBDA"), ranks("DABC"), ranks("BDAC")], "CDB", "BDAC"),
    ("F07", [ranks("CABD"), ranks("CDBA")], "CC", "CBAD"),
    ("F08", [ranks("CBDA"), ranks("DCBA"), {"D": 1, "B": 2, "C": 2, "A": 4}], "CDD", "DCBA"),
    ("F09", [ranks("CBDA"), {"D": 1, "B": 2, "C": 2, "A": 4}, {"D": 1, "B": 2, "C": 2, "A": 4}], "CDD", "DCBA"),
    ("F10", [{"C": 1, "A": 2, "B": 2, "D": 4}, {"D": 1, "A": 2, "B": 2, "C": 4}, {"D": 1, "C": 2, "A": 3, "B": 3}], "CDD", "DCAB"),
]
for name, race_ranks, winners, expected in final_cases:
    assert final_order(race_ranks, winners) == list(expected), name
assert final_order([ranks("CBDA"), ranks("DABC")], "CD") == list("DABC")
assert [int(c == "B") for c in competitors] == [0, 1, 0, 0]
assert [ranks("BCDA")[c] for c in competitors] == [4, 1, 2, 3]
assert [credits[c] + int(c == "B") for c in competitors] == [1, 2, 0, 0]

terminal = Counter()
nonterminal = 0
winner_sequences = set()


def enumerate_histories(history, wins):
    global nonterminal
    if max(wins.values()) >= 2:
        assert len(history) <= 3
        terminal[len(history)] += 1
        winner_sequences.add("".join(order[0] for order in history))
    else:
        nonterminal += 1
        assert len(history) < 3
        for order in itertools.permutations(competitors):
            next_wins = dict(wins)
            next_wins[order[0]] += 1
            enumerate_histories(history + [order], next_wins)


enumerate_histories([], credits)
expected_sequences = {"A", "B", "CA", "CB", "CC", "DA", "DB", "DD", "CDA", "CDB", "CDC", "CDD", "DCA", "DCB", "DCC", "DCD"}
assert winner_sequences == expected_sequences
assert terminal == {1: 12, 2: 216, 3: 1728}
assert sum(terminal.values()) == 1956
assert nonterminal == 85

q = [f"q{i}" for i in range(1, 21)]
quarterfinal = ["q8", "q10", "q6", "q9", "q7"]
semifinal = ["q10", "q4", "q8", "q3", "q5"]
assert set(semifinal) == set(q[2:5] + quarterfinal[:2])
assert set(["q1", "q2", "q10", "q4"]) == set(q[:2] + semifinal[:2])
symbol_to_competitor = dict(zip(competitors, ["q1", "q2", "q10", "q4"]))
event_orders = {
    "E01": q,
    "E02": q[:5] + quarterfinal + q[10:],
    "E03": q[:2] + semifinal + quarterfinal[2:] + q[10:],
}
for event_name, case_name in [("E04", "F02"), ("E05", "F04"), ("E06", "F05")]:
    case = next(case for case in final_cases if case[0] == case_name)
    event_orders[event_name] = [symbol_to_competitor[c] for c in final_order(case[1], case[2])] + semifinal[2:] + quarterfinal[2:] + q[10:]
expected_first_ten = {
    "E01": [1, 2, 3, 4, 5, 6, 7, 8, 9, 10],
    "E02": [1, 2, 3, 4, 5, 8, 10, 6, 9, 7],
    "E03": [1, 2, 10, 4, 8, 3, 5, 6, 9, 7],
    "E04": [2, 1, 10, 4, 8, 3, 5, 6, 9, 7],
    "E05": [10, 2, 1, 4, 8, 3, 5, 6, 9, 7],
    "E06": [1, 10, 4, 2, 8, 3, 5, 6, 9, 7],
}
for name, order in event_orders.items():
    assert len(order) == len(set(order)) == 20, name
    assert set(order) == set(q), name
    assert order[:10] == [f"q{i}" for i in expected_first_ten[name]], name
    assert order[10:] == q[10:], name
assert final_order([ranks("CDBA")], "C") == list("CBAD")

result = {
    "purpose": "Proposal arithmetic and fixture consistency only; not production Java validation",
    "qualificationBoundaryCases": len(prefixes),
    "qualificationPairCases": len(qualification_cases),
    "qualificationTripleOrder": "BCA",
    "separateDiscardPoolExamples": 2,
    "winCellLegRankExample": "I21",
    "twoRaceLiveOrder": "DABC",
    "literalFinalCases": len(final_cases),
    "completeEventCases": len(event_orders),
    "terminalWinnerSequences": sorted(winner_sequences, key=lambda s: (len(s), s)),
    "terminalFinishHistoriesByLength": dict(sorted(terminal.items())),
    "terminalFinishHistories": sum(terminal.values()),
    "nonterminalFinishPrefixes": nonterminal,
    "result": "PASS",
}
Path(__file__).with_name("example-validation.json").write_text(json.dumps(result, indent=2) + "\n")
print(json.dumps(result, indent=2))
