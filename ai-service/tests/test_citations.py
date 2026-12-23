import pytest

from app.core.telemetry import GenerationMetrics
from app.services.citations import (
    document_numbers, publish_citations, repair_citations, validate_web_text, web_metadata,
)

FIRST = "web:" + "1" * 24
SECOND = "web:" + "2" * 24
THIRD = "web:" + "3" * 24


def marker(identifier):
    return f"[[cite:{identifier}]]"


def metadata(url):
    return dict(sourceId="bea", sourceName="BEA", title="GDP release", type="web_publication",
                provider="parallel", url=url)


def test_same_document_is_grouped_and_sources_are_numbered_at_first_mention():
    evidence = {FIRST: metadata("https://www.bea.gov/a"), SECOND: metadata("https://www.bea.gov/a"),
                THIRD: metadata("https://www.bea.gov/b")}
    metrics = GenerationMetrics("mock", False, 0, 0)
    result = f"One. {marker(SECOND)} {marker(FIRST)} {marker(THIRD)}\nTwo. {marker(FIRST)}"
    assert validate_web_text(result, evidence, metrics) == result
    assert publish_citations(result, evidence, metrics) == (
        "One. [1](#sapio-cite-1) [2](#sapio-cite-2)\nTwo. [1](#sapio-cite-1)")
    assert [citation.number for citation in metrics.citations] == [1, 2]


@pytest.mark.parametrize("text", [
    "Claim. [[cite:unknown]]",
    f"Claim. {marker(SECOND)}",
    f"Claim. {marker(FIRST)}\nUnsupported other claim.",
    f"Claim. {marker(FIRST)} https://example.test/",
    f"<script>bad</script> {marker(FIRST)}",
    f"Claim. {marker(FIRST)} [[cite:web:bad]]",
])
def test_unavailable_evidence_invalid_syntax_and_model_links_fail_closed(text):
    metrics = GenerationMetrics("mock", True, 0, 0)
    assert validate_web_text(text, {FIRST: metadata("https://www.bea.gov/a")}, metrics) is None
    assert metrics.citation_stats["abstained"] is True


def test_metadata_checks_source_and_preserves_unknown_dates():
    evidence = {"canonical_url": "https://www.bea.gov/a", "provider": "parallel", "source_id": "bea",
                "title": "Synthetic", "excerpts": ["example"], "evidence_id": FIRST}
    assert web_metadata(evidence)["publicationDate"] is None
    assert "excerpts" not in web_metadata(evidence)
    assert web_metadata({**evidence, "source_id": "sec-edgar"}) is None
    assert web_metadata({**evidence, "canonical_url": "https://www.bea.gov.example.test/a"}) is None


def test_normalizes_reference_on_following_line_and_final_period():
    metrics = GenerationMetrics("mock", False, 0, 0)
    evidence = {FIRST: metadata("https://www.bea.gov/a")}
    assert validate_web_text(f"Claim.\n{marker(FIRST)}", evidence, metrics) == f"Claim. {marker(FIRST)}"
    assert validate_web_text(f"Claim {marker(FIRST)}.", evidence, metrics) == f"Claim. {marker(FIRST)}"


def test_financial_calculation_groups_input_observations_without_fabricated_link():
    from app.services.citations import financial_metadata

    ids = ["fmp:" + char * 64 for char in "ab"]
    rows = [{"evidenceId": identifier, "status": "available", "metric": "revenue", "fiscalPeriod": "FY",
             "fiscalYear": str(year), "periodEnd": f"{year}-12-31", "currency": "USD", "unit": "currency"}
            for identifier, year in zip(ids, [2024, 2025])]
    records = [{"sourceId": "fmp", "provider": "FMP", "status": "available", "retrievedAt": "2026-01-03T00:00:00Z",
                "data": {"symbol": "DEMO", "facts": rows}}]
    evidence = financial_metadata(records, [("calculate_percentage_change", {"evidence": rows})])
    metrics = GenerationMetrics("mock", False, 0, 0)
    assert publish_citations("Revenue change: 25%. " + " ".join(map(marker, ids)), evidence, metrics).endswith(
        "[1](#sapio-cite-1)")
    assert len(metrics.citations) == 1
    assert metrics.citations[0].url is None
    assert [row.reportingPeriod for row in metrics.citations[0].observations] == ["FY 2024", "FY 2025"]
    assert all(row.methodology for row in metrics.citations[0].observations)


def test_short_aliases_are_request_local_and_resolve_only_visible_evidence():
    metrics = GenerationMetrics("mock", False, 0, 0)
    evidence = {FIRST: metadata("https://www.bea.gov/a")}
    assert validate_web_text("Claim. [E1]", evidence, metrics, {"E1": FIRST}) == f"Claim. {marker(FIRST)}"
    assert validate_web_text("Claim. [E1]", evidence, metrics, {"E1": SECOND}) is None
    assert validate_web_text("Claim. [E2]", evidence, metrics, {"E1": FIRST}) is None
    assert validate_web_text(f"Claim. {marker(FIRST)}", evidence, metrics, {"E1": FIRST}) is None


def test_metrics_distinguish_abstention_malformed_and_unknown_alias():
    metrics = GenerationMetrics("mock", False, 0, 0)
    evidence = {FIRST: metadata("https://www.bea.gov/a")}
    for text, reason in [
        ("INSUFFICIENT_EVIDENCE", "model_abstained"),
        ("Claim. [E01]", "malformed_reference"),
        ("Claim. [E99]", "unknown_reference"),
    ]:
        assert validate_web_text(text, evidence, metrics, {"E1": FIRST}) is None
        assert metrics.citation_stats["reason"] == reason


def test_structural_headings_are_allowed_but_factual_headings_require_evidence():
    metrics = GenerationMetrics("mock", False, 0, 0)
    evidence = {FIRST: metadata("https://www.bea.gov/a")}
    aliases = {"E1": FIRST}
    assert validate_web_text("## Risk Factors\nClaim. [E1]", evidence, metrics, aliases) == (
        f"## Risk Factors\nClaim. {marker(FIRST)}")
    assert validate_web_text("**Résumé**\nClaim. [E1]", evidence, metrics, aliases)
    assert validate_web_text("Risk Factors\n---\nClaim. [E1]", evidence, metrics, aliases)
    assert validate_web_text("GDP rose 4.3%\n---\nClaim. [E1]", evidence, metrics, aliases) is None
    assert validate_web_text("## GDP rose 4.3%\nClaim. [E1]", evidence, metrics, aliases) is None
    assert validate_web_text("## GDP rose 4.3% [E1]", evidence, metrics, aliases)
    assert validate_web_text("## Risk Factors\nClaim. [E2]", evidence, metrics, aliases) is None
    assert validate_web_text("## Risk Factors", evidence, metrics, aliases) is None


def test_document_prose_may_omit_citations_on_framing_lines():
    metrics = GenerationMetrics("mock", False, 0, 0)
    evidence = {FIRST: {**metadata("https://www.bea.gov/a"), "type": "sec_filing_document",
                        "_numbers": document_numbers("Revenue was 10.")}}
    aliases = {"E1": FIRST}
    assert validate_web_text("Overview of the filing.\nRevenue was 10. [E1]", evidence, metrics, aliases,
                             allow_uncited_prose=True)
    assert validate_web_text("Revenue was 10.\nThis is interpretation.", evidence, metrics, aliases,
                             allow_uncited_prose=True) is None
    repaired = repair_citations("Revenue was 10. This is interpretation.", evidence, aliases)
    assert repaired and "[E1]" in repaired
    assert validate_web_text(repaired, evidence, metrics, aliases, allow_uncited_prose=True)
    absent = validate_web_text(
        "The 10-K does not contain any discussion of traffic. [E1]", evidence, metrics, aliases,
        allow_uncited_prose=True)
    assert absent is None
    assert metrics.citation_stats["reason"] == "unsupported_absence"


def test_web_and_indexed_passages_share_a_source_at_the_same_url():
    url = "https://www.bea.gov/a"
    first, second = "doc-" + "a" * 64, "doc-" + "b" * 64

    def indexed(identifier, page):
        return {
            **metadata(url), "provider": "sapios-rag", "type": "indexed_document",
            "documentIdentifier": "c" * 64,
            "passage": {"evidenceId": identifier, "chunkId": identifier[4:],
                        "documentVersion": "d" * 64, "page": page},
        }

    metrics = GenerationMetrics("mock", False, 0, 0)
    text = f"One. {marker(FIRST)}\nTwo. {marker(first)} {marker(second)}\nThree. {marker(first)}"
    evidence = {FIRST: metadata(url), first: indexed(first, 7), second: indexed(second, 8)}
    assert publish_citations(text, evidence, metrics) == "\n".join(
        f"{word}. [1](#sapio-cite-1)" for word in ("One", "Two", "Three")
    )
    source, = metrics.citations
    assert [passage.evidenceId for passage in source.passages] == [first, second]
