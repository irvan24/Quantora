import pytest

from app.schemas.chat import ChatMessage
from app.services.evidence_routing import route_evidence


@pytest.mark.parametrize(("question", "expected"), [
    ("What is a 10-K?", "education"),
    ("How do ETFs work?", "general"),
    ("Explain in one sentence what amortization means.", "education"),
    ("Where are Contoso's international net sales reported?", "document"),
    ("What was the reported contractor invoice amount?", "document"),
    ("Summarize the amounts in the archived purchase note.", "document"),
    ("Search Contoso fiscal 2025 disclosures.", "document"),
    ("What was Contoso's repurchase authorization in FY2026?", "document"),
    ("What was NASDAQ:CONT total revenue in FY2026?", "financial"),
    ("What was NASDAQ:CONT total revenue in Q2 FY2026?", "document"),
    ("How much did it spend on dividends in FY2026?", "clarify"),
    ("What is Contoso's stock price today?", "market"),
    ("What is the latest inflation figure?", "current"),
    ("Calculate the percentage change from 100 to 125.", "calculation"),
    ("Calculate the change in net sales using the annual report.", "research_calculation"),
    ("Which should I sell today, Contoso or Fabrikam?", "advice"),
])
def test_evidence_routes(question, expected):
    assert route_evidence([ChatMessage(role="user", content=question)]).kind == expected


def test_followup_reuses_user_grounded_subject():
    route = route_evidence([
        ChatMessage(role="user", content="Focus on Contoso's repurchase authorization in the annual report."),
        ChatMessage(role="assistant", content="Please specify what you want to compare."),
        ChatMessage(role="user", content="And how much was still available?"),
    ])
    assert route.kind == "document"
    assert "Contoso" in route.query


def test_calculator_uses_literal_explicit_operands():
    route = route_evidence([ChatMessage(role="user", content="Calcule la variation en pourcentage de 100 à 125.")])
    assert route.operands == ("100", "125")


def test_explicit_multiple_tickers_keep_distinct_company_scopes():
    route = route_evidence([ChatMessage(
        role="user", content="Compare FY2026 operating cash flow using the annual reports for $CONT and $FAB."
    )])
    assert route.kind == "document"
    assert route.tickers == ("CONT", "FAB")


def test_document_calculation_rejects_wrong_operation_and_unseen_operand():
    from app.services.chat_service import _grounded_document_calculation

    passages = ["FY2026 lease payments were US$17.8 billion, including US$2.8 billion due within one year."]
    args = {"initial_value": "2.8", "final_value": "17.8"}
    question = "Calculate the difference using the annual report."
    assert _grounded_document_calculation({"name": "calculate_difference", "args": args}, passages, question)
    assert not _grounded_document_calculation({"name": "calculate_percentage_growth", "args": args}, passages, question)
    assert not _grounded_document_calculation({"name": "calculate_difference", "args": dict(args, initial_value="12")},
                                              passages, question)
