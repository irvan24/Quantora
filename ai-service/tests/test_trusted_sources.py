import json
from pathlib import Path

import pytest

from app.services.financial_provenance import attach_financial_provenance
from app.services.trusted_sources import Category, TrustedSources, trusted_sources

REGISTRY = Path(__file__).parents[1] / "app" / "data" / "trusted_sources.json"


def test_selection_distinguishes_evidential_authority_and_retrieval_priority():
    sources = trusted_sources()
    assert sources.version == 1
    assert len(json.loads(REGISTRY.read_text())["sources"]) == 14
    assert sources.get_source("unknown") is None
    assert sources.get_preferred_sources(Category.STATEMENTS, "US")[0].id == "sec-edgar"
    assert sources.get_preferred_sources(Category.STATEMENTS, "US", operational=True)[0].id == "fmp"
    assert [s.id for s in sources.get_preferred_sources(Category.MACRO, "FR")] == ["insee"]
    assert [s.id for s in sources.get_preferred_sources(Category.MACRO, "US")] == ["bea", "fred"]
    assert sources.get_preferred_sources(Category.MONETARY_POLICY, "EU")[0].id == "ecb"
    assert sources.get_preferred_sources(Category.TAX, "FR")[0].id == "impots-gouv"
    assert "market_timestamp" in sources.get_evidence_rule(Category.MARKET_DATA).required
    assert "fiscal_period" in sources.get_evidence_rule(Category.STATEMENTS).required
    assert "commercial" in sources.get_source_usage_constraints("fmp").lower()


@pytest.mark.parametrize("url", [
    "https://sec.gov.example.com", "https://fake.sec.gov", "https://sec.gov@evil.test",
    "https://evil.test@sec.gov", "https://sec.gov:443", "http://sec.gov", "//sec.gov",
    "https://sec.gov.", "https://ѕec.gov", "https://xn--sec-9cd.gov", "https://sec.gov\\@evil.test",
    "https://sec.gov\n.evil.test", "https://%73ec.gov", "https://127.0.0.1", "https://[::1]",
])
def test_url_validation_rejects_malformed_and_unlisted_hosts(url):
    assert trusted_sources().resolve_source_from_url(url) is None


def test_exact_domains_and_conditional_availability():
    sources = trusted_sources()
    assert sources.validate_source_url("https://DATA.SEC.GOV/submissions/a.json", source_id="sec-edgar")
    assert not sources.validate_source_url("https://www.sec.gov/", source_id="fmp")
    assert not sources.is_source_available("sec-edgar")
    assert not sources.is_source_available("fmp")
    assert sources.is_source_available("fmp", financial_enabled=True)
    assert not sources.is_source_available("sapios-learn", publication_status="draft", editorial_approved=True, content_version=1)
    assert not sources.is_source_available("sapios-learn", publication_status="published", content_version=1)
    assert sources.is_source_available("sapios-learn", publication_status="published", editorial_approved=True, content_version=1)


@pytest.mark.parametrize("defect", ["duplicate", "duplicate_host", "invalid_host", "missing_rule", "wrong_website"])
def test_invalid_registry_fails_loading(tmp_path, defect):
    data = json.loads(REGISTRY.read_text())
    first, second = data["sources"][:2]
    match defect:
        case "duplicate":
            second["id"] = first["id"]
        case "duplicate_host":
            second["hosts"].extend(first["hosts"])
        case "invalid_host":
            second["hosts"].append("*.sec.gov")
        case "missing_rule":
            data["evidence_rules"].pop(Category.TAX)
        case "wrong_website":
            second["website"] = "https://sec.gov.example.com"
    path = tmp_path / "registry.json"
    path.write_text(json.dumps(data))
    with pytest.raises(ValueError):
        TrustedSources(path)


def test_investor_relations_requires_individually_verified_host_and_matching_issuer(tmp_path):
    data = json.loads(REGISTRY.read_text())
    company = next(s for s in data["sources"] if s["id"] == "company-ir")
    company["issuer_hosts"] = [{"host":"investors.demo.example", "issuer_id":"demo", "verified_on":"2026-12-09"}]
    path = tmp_path / "registry.json"
    path.write_text(json.dumps(data))
    sources = TrustedSources(path)
    url = "https://investors.demo.example/reports"
    assert sources.validate_source_url(url, source_id="company-ir", issuer_id="demo")
    assert not sources.validate_source_url(url, issuer_id="another")
    assert not sources.validate_source_url(url)


def test_provenance_keeps_unknown_timestamp_and_provider_explicit():
    result = {"provider": "unregistered", "data": {"facts": []}, "retrievedAt": "2026-12-09"}
    enriched = attach_financial_provenance(result)
    assert enriched["sourceId"] is None
    assert enriched["originalPublisher"] is None
    assert enriched["retrievedAt"] is None
