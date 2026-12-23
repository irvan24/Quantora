from app.evaluations.rag import citation_shape, numeric_check, ranks_score


def test_retrieval_scoring_keeps_candidate_recall_separate_from_final_order():
    relevant = {"a", "b"}
    score = ranks_score(["d", "a", "e", "f", "g", "b"], relevant, ["a", "b", "c"])
    assert score["p1"] == 0
    assert score["p5"] == 0.2
    assert score["r5"] == 0.5
    assert score["r10"] == score["candidate_recall"] == 1
    assert score["mrr"] == 0.5


def test_numeric_and_citation_checks_defer_or_reject_missing_constraints():
    assert numeric_check("RAG-010", "Remaining: US$15.0 billion.") == "passed"
    assert numeric_check("RAG-010", "Remaining: US$15.0 million.") == "pending_manual_review"
    assert numeric_check("RAG-029", "It fell by 3.9 percentage points.") == "pending_manual_review"
    assert numeric_check("RAG-047", "The effect was 0.3 percentage points more unfavorable.") == "passed"
    assert numeric_check("RAG-046", "Cash dividends were US$974 million and US$834 million.") is None
    assert citation_shape({"answer": "Fact. [1](#sapio-cite-1)", "citations": [{"number": 1}]})
    assert not citation_shape({"answer": "Fact. [E99]", "citations": []})
    assert not citation_shape({"answer": "Fact. [1](#sapio-cite-2)", "citations": [{"number": 1}]})
