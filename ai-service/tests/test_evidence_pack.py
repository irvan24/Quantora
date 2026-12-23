from types import SimpleNamespace

from app.core.config import Settings
from app.schemas.chat import ChatMessage
from app.services.context_service import ContextService
from app.services.domain import PRIVATE, continues_previous, scope
from app.services.evidence_pack import bilingual_query, boilerplate, select_passages, shorten
from app.services.evidence_routing import route_evidence


def test_bilingual_query_adds_the_missing_language_without_dropping_the_original():
    query = bilingual_query("risques de chaîne d'approvisionnement")
    assert "approvisionnement" in query and "supply" in query
    assert bilingual_query("supply chain risks") .count("supply") >= 1
    traffic = bilingual_query("trafic des restaurants")
    assert "traffic" in traffic and "guest" in traffic


def test_select_passages_drops_cover_boilerplate_and_prefers_uncovered_terms():
    items = [
        {"excerpt": "UNITED STATES SECURITIES AND EXCHANGE COMMISSION Washington, D.C. 20549 FORM 10-K"},
        {"excerpt": "Our industry is highly competitive and includes national and regional retailers."},
        {"excerpt": "Our industry is highly competitive and includes national and regional retailers."},
        {"excerpt": "Gross margin pressure reflected commodity costs and promotional activity."},
        {"excerpt": "FORM 10-K"},
    ]
    selected = select_passages(items, "concurrence et marges")
    texts = [item["excerpt"] for item in selected]
    assert all(not boilerplate(text) for text in texts)
    assert any("competitive" in text for text in texts)
    assert any("margin" in text for text in texts)
    assert len(texts) == 2


def test_fingerprint_does_not_collapse_passages_that_share_a_long_prefix():
    shared = "Risk factor disclosure. " + ("x" * 300)
    selected = select_passages([
        {"excerpt": shared + " First issuer-specific supply constraint."},
        {"excerpt": shared + " Second issuer-specific margin pressure."},
    ], "supply margin")
    assert len(selected) == 2


def test_shorten_keeps_a_sentence_with_figures_when_the_full_passage_cannot_fit():
    text = ("Cover language without figures. "
            "Comparable sales increased 4.2 percent and guest counts rose in the United States. "
            + ("padding " * 80))
    shortened = shorten(text, lambda candidate: len(candidate) <= 120)
    assert "4.2" in shortened
    assert len(shortened) <= 120


def test_shorten_never_cuts_inside_a_reported_figure():
    text = "Net sales were 159400000000 dollars in the latest fiscal year. " + ("padding " * 40)
    kept = shorten(text, lambda candidate: len(candidate) <= 40)
    dropped = shorten(text, lambda candidate: len(candidate) <= 20)
    assert "159400000000" in kept
    assert "15940000000 " not in kept and not kept.rstrip(".").endswith("15940000000")
    assert "1594" not in dropped
    grouped = "Net sales were 159 400 000 dollars. " + ("padding " * 20)
    grouped_short = shorten(grouped, lambda candidate: len(candidate) <= 22)
    assert "159 400 000" not in grouped_short
    assert not grouped_short.endswith("159")


def test_shorten_keeps_an_unspaced_non_numeric_run_when_that_is_the_only_text():
    text = "x" * 80
    shortened = shorten(text, lambda candidate: len(candidate) <= 20)
    assert shortened
    assert set(shortened) <= {"x"}
    assert len(shortened) <= 20


def test_evidence_budget_leaves_room_for_a_body_excerpt_after_the_live_hd_prompt():
    context = ContextService(Settings())
    # Live HD reconstruction: ~5213 prompt tokens and a former 1400 synthesis reserve left 81.
    remaining = context.evidence_budget(5213, 0, reserve=256, per_call=900)
    assert remaining >= 245
    assert context.prompt_budget == 8192 - 1024 - 256


def test_private_marker_no_longer_treats_an_indexed_public_filing_as_private():
    assert not PRIVATE.search("Dans le 10-K indexé de $JNJ, que disent les passages sur les risques ?")
    assert PRIVATE.search("Summarize my uploaded documents on liquidity.")
    assert PRIVATE.search("Read the private notes attached to this thread.")


def test_follow_up_without_a_ticker_keeps_the_previous_document_subject():
    previous = "Dans le dernier 10-K de $MCD, que dit la direction sur le trafic des restaurants, et quel chiffre d'affaires annuel est reporté ?"
    follow = "D'après les éléments précédents, précise ce que ces preuves disent vraiment sur le trafic, sans inventer."
    messages = [ChatMessage(role="user", content=previous),
                ChatMessage(role="assistant", content="Je ne dispose pas de preuves vérifiées suffisantes pour répondre."),
                ChatMessage(role="user", content=follow)]
    assert continues_previous(follow.casefold(), previous.casefold())
    assert scope(messages) == "allowed"
    route = route_evidence(messages)
    assert route.kind == "document"
    assert "MCD" in route.query and "trafic" in route.query


def test_unrelated_later_question_does_not_inherit_the_previous_finance_scope():
    messages = [ChatMessage(role="user", content="What is a bond?"),
                ChatMessage(role="user", content="Tell me about Paris museums.")]
    assert scope(messages) == "out_of_scope"
    assert route_evidence(messages).kind == "general"


def test_unrelated_later_question_does_not_inherit_a_previous_filing_just_because_evidence_exists():
    previous = "Dans le dernier 10-K de $MCD, que dit la direction sur le trafic des restaurants ?"
    later = "Tell me about Paris museums."
    messages = [ChatMessage(role="user", content=previous),
                ChatMessage(role="assistant", content="Guest counts were discussed in the filing."),
                ChatMessage(role="user", content=later)]
    route = route_evidence(messages, prior_evidence=True)
    assert route.kind != "document" or "MCD" not in (route.query or "")


def test_fit_context_shortens_instead_of_returning_an_empty_list():
    import json
    from app.tools.document_search import encode, fit_context

    ctx = ContextService(Settings())
    ctx.tokenizer = SimpleNamespace(encode=lambda text, **_: SimpleNamespace(ids=range(len(text))))
    first = {"cite": "E1", "content": "Share repurchase authorization was US$12 billion. " + "x" * 400,
             "evidence_id": "doc-first", "provenance": {"page": 7}}
    fitted, count, _ = fit_context(ctx, [first], encode, remaining=180)
    payload = json.loads(fitted)
    assert count == 1
    assert payload[0]["content"].startswith("Share repurchase authorization was US$12 billion.")
    assert len(payload[0]["content"]) < len(first["content"])
