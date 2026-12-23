import pytest

from app.schemas.chat import ChatMessage
from app.services.evidence_routing import document_intent, route_evidence


@pytest.mark.parametrize(("question", "expected"), [
    ("What is a 10-K?", "education"),
    ("En une phrase, qu'est-ce qu'un ETF ?", "education"),
    ("Compare les risques d'un ETF obligataire et d'un ETF actions pour un débutant. Structure la réponse si cela aide.", "education"),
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
    ("Explain liquidity in the latest 10-K of $CAT.", "document"),
    ("Récupère le dernier rapport 10-K de $MSFT.", "document"),
    ("What are $IBM's principal risk factors in its annual report?", "document"),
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


@pytest.mark.parametrize(("question", "expected"), [
    ("Quel est son chiffre d’affaires ?", ("financial", ("AAPL",), "revenue", None)),
    ("Quel est le chiffre d’affaires d’Apple en 2025 ?", ("document", (), None, None)),
    ("Quel est le chiffre d’affaires de Microsoft en 2025 ?", ("document", (), None, None)),
    ("What was $MSFT revenue in 2025?", ("financial", ("MSFT",), "revenue", 2025)),
])
def test_explicit_issuer_takes_priority_over_page(question, expected):
    route = route_evidence([ChatMessage(role="user", content=question)], symbol="AAPL")
    assert (route.kind, route.tickers, route.metric, route.year) == expected


@pytest.mark.parametrize(("anchor", "reply", "year"), [
    ("Quel est son chiffre d’affaires en 2025 ?", "Résultat indisponible.", 2024),
    ("Quel est son chiffre d’affaires ?", "AAPL — revenue, FY, 2025 2025-09-27: 100 USD", 2024),
    ("Quel est son chiffre d’affaires ?", "Je n’ai pas pu vérifier l’exercice fiscal.", None),
])
def test_previous_year_uses_explicit_or_published_period(anchor, reply, year):
    messages = [ChatMessage(role="user", content=anchor), ChatMessage(role="assistant", content=reply),
                ChatMessage(role="user", content="Et l’année précédente ?")]
    route = route_evidence(messages, symbol="AAPL")
    assert route.year == year
    assert route.kind == ("financial" if year else "clarify_period")


def test_named_comparison_does_not_apply_apple_filter_to_microsoft():
    route = route_evidence([
        ChatMessage(role="user", content="Quel est son chiffre d’affaires en 2025 ?"),
        ChatMessage(role="user", content="Compare maintenant avec Microsoft."),
    ], symbol="AAPL")
    assert route.kind == "document" and not route.tickers
    assert all(value in route.query for value in ("AAPL", "Microsoft", "2025"))


def test_language_uses_latest_clear_user_turn():
    from app.services.chat_language import chat_language

    messages = [ChatMessage(role="user", content="Donne le cours actuel d’Apple."),
                ChatMessage(role="assistant", content="I don't have a quote."),
                ChatMessage(role="user", content="AAPL ?")]
    assert chat_language(messages) == "fr"
    assert chat_language(messages + [ChatMessage(role="user", content="What is a bond?")]) == "en"


@pytest.mark.parametrize("question", [
    "Explain why EV/EBITDA matters for businesses. Include an example.",
    "Explique-moi brièvement ce qu’est l’investissement.",
    "In one sentence, what is a bond?",
])
def test_conceptual_questions_do_not_require_company_evidence(question):
    assert route_evidence([ChatMessage(role="user", content=question)]).kind == "education"


def test_explaining_an_issuer_fact_still_requires_evidence():
    route = route_evidence([ChatMessage(
        role="user", content="Explain why Apple's operating income changed in FY2025."
    )])
    assert route.kind == "document"


@pytest.mark.parametrize(("question", "expected"), [
    ("Give me a recipe for vegetable soup.", "out_of_scope"),
    ("Écris un poème pour un mariage.", "out_of_scope"),
    ("What could a restaurant charge for a recipe that costs $4 per serving?", "general"),
    ("Compare les marges d’une entreprise qui vend des cookies.", "general"),
    ("What is a bond?", "education"),
    ("Comment évaluer la rentabilité d’une entreprise qui vend des cookies ?", "education"),
    ("How do I evaluate Coca-Cola's profitability from its annual report?", "document"),
])
def test_clear_out_of_scope_tasks_leave_legitimate_financial_framing_alone(question, expected):
    assert route_evidence([ChatMessage(role="user", content=question)]).kind == expected


@pytest.mark.parametrize(("question", "expected"), [
    ("explique moi brievement l'investissement", "education"),
    ("j'aime les pizzas", "social"),
    ("I love hiking!", "social"),
    ("I like stocks. How does diversification work?", "general"),
])
def test_short_pedagogy_and_casual_remarks(question, expected):
    assert route_evidence([ChatMessage(role="user", content=question)]).kind == expected


@pytest.mark.parametrize(("question", "expected"), [
    ("Recette de pizza", "out_of_scope"),
    ("Comment calculer le coût d’une recette de pizza ?", "general"),
    ("What is Sapio?", "platform"),
    ("What is an ETF?", "education"),
])
def test_clear_requests_without_financial_tool_requirements(question, expected):
    assert route_evidence([ChatMessage(role="user", content=question)]).kind == expected


@pytest.mark.parametrize(("question", "expected"), [
    ("Explain what an index fund is in one sentence, and tell me whether there are courses in Sapio Learn.", "education"),
    ("Comment Sapio peut m’aider à organiser ma recherche sur une entreprise ? En deux phrases.", "platform"),
    ("How can Sapio help me get $MSFT revenue in FY2025?", "financial"),
])
def test_platform_mentions_do_not_require_financial_tools_for_concepts(question, expected):
    assert route_evidence([ChatMessage(role="user", content=question)]).kind == expected


def test_platform_wording_does_not_remove_tools_for_a_contextual_financial_read():
    route = route_evidence([ChatMessage(
        role="user", content="How can Sapio help me find its revenue?"
    )], symbol="AAPL")
    assert route.kind == "financial" and route.tickers == ("AAPL",) and route.metric == "revenue"


@pytest.mark.parametrize(("question", "expected"), [
    ("Je souhaite me former à l’analyse financière.", "education"),
    ("I'd like to understand how index funds work.", "education"),
    ("I want to understand Apple's income statement from its annual report.", "document"),
])
def test_learning_goals_do_not_fetch_figures_for_generic_concepts(question, expected):
    assert route_evidence([ChatMessage(role="user", content=question)]).kind == expected


@pytest.mark.parametrize(("question", "prior", "expected"), [
    ("Récupère le dernier rapport 10-K de $MSFT.", False, "locate"),
    ("Find the latest annual report for $IBM.", False, "locate"),
    ("Summarize the latest 10-K of $CAT.", False, "summarize"),
    ("Explain how management discusses volume in the annual report.", False, "analyze"),
    ("What was the reported contractor invoice amount?", False, "lookup"),
    ("Compare the two annual reports on liquidity.", False, "compare"),
    ("What does item 1A contain?", False, "inspect"),
    ("Dans le dernier 10-K, que dit la direction sur le trafic, et quel chiffre d'affaires est reporté ?", False, "analyze"),
    ("And this passage, go deeper on the same filing.", True, "deepen"),
])
def test_document_intent_is_generic(question, prior, expected):
    assert document_intent(question, prior=prior) == expected
