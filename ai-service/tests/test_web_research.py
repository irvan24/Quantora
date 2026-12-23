from app.services.tool_service import WebState
from app.services.trusted_sources import Category
from app.services.web_research import (
    needed_web_calls, prior_web_relevant, search_args, seed_prior_sources, thin_web_evidence, web_category,
    web_jurisdiction,
)
from app.tools.web_search import public_url

BEA = "https://www.bea.gov/data/gdp"
PRIOR_ID = "web:" + "a" * 24


def test_search_plan_follows_intent_and_jurisdiction():
    assert web_category("What is the latest US GDP estimate?") == Category.MACRO
    assert web_jurisdiction("What is the latest US GDP estimate?") == "US"
    assert web_category("Dernière décision de politique monétaire de la BCE") == Category.MONETARY_POLICY
    assert web_jurisdiction("Inflation en France") == "FR"
    args = search_args("What is the latest US GDP estimate?")
    assert args["category"] == "macroeconomics" and args["jurisdiction"] == "US"
    complementary = search_args("What is the latest US GDP estimate?", complementary=True)
    assert len(complementary["queries"]) == 2
    assert complementary["queries"][0] != complementary["queries"][1]


def test_thin_excerpts_and_prior_public_urls_are_reusable():
    assert thin_web_evidence([]) and thin_web_evidence([{"excerpts": ["short"]}])
    assert not thin_web_evidence([{"excerpts": ["A" * 80]}])
    state = WebState()
    seed_prior_sources(state, [{
        "evidenceId": PRIOR_ID, "provider": "parallel", "url": BEA, "title": "GDP",
    }, {
        "evidenceId": "web:" + "b" * 24, "provider": "parallel",
        "url": "https://www.reuters.com/gdp", "title": "Reuters",
    }])
    assert list(state.discovered) == [PRIOR_ID]
    assert state.discovered[PRIOR_ID]["canonical_url"] == public_url(BEA)[0]
    assert prior_web_relevant("What is the latest GDP figure?", state.discovered)
    assert not prior_web_relevant("What is duration?", state.discovered)


def test_bounded_follow_up_extracts_then_searches_again():
    state = WebState()
    state.discovered[PRIOR_ID] = {
        "evidence_id": PRIOR_ID, "canonical_url": BEA, "title": "GDP", "excerpts": ["short"],
    }
    state.calls["web_search"] = 1
    extract = needed_web_calls("latest GDP", state, searched=True, extracted=False, private_evidence=False)
    assert extract[0]["name"] == "web_extract"
    state.calls["web_extract"] = 1
    state.evidence[BEA] = {"excerpts": ["short"]}
    second = needed_web_calls("latest GDP", state, searched=True, extracted=True, private_evidence=False)
    assert second[0]["name"] == "web_search" and len(second[0]["args"]["queries"]) == 2
    state.calls["web_search"] = 2
    assert needed_web_calls("latest GDP", state, searched=True, extracted=True, private_evidence=False) == []
    assert needed_web_calls("latest GDP", state, searched=True, extracted=False, private_evidence=True) == []


def test_document_miss_can_schedule_one_complementary_search():
    state = WebState()
    calls = needed_web_calls(
        "Analyse the issuer risks", state, searched=False, extracted=False, private_evidence=False,
        document_thin=True, primary_attempted=True,
    )
    assert calls[0]["name"] == "web_search" and calls[0]["id"] == "complementary-web"
