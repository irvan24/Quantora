import pytest

from app.core.telemetry import GenerationMetrics
from app.services.citations import (
    document_numbers, drop_empty_headings, normalize_citation_aliases, publish_citations, repair_citations,
    validate_web_text, web_metadata,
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
    assert validate_web_text(f"Claim {marker(FIRST)}.", evidence, metrics) == f"Claim {marker(FIRST)}."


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


def test_empty_headings_are_removed_after_unsupported_claims():
    assert drop_empty_headings("## Les chiffres disponibles\n\n## Lecture\nLa marge progresse.") == (
        "## Lecture\nLa marge progresse.")
    assert drop_empty_headings("# Titre\n\n## Lecture\nLa marge progresse.") == (
        "# Titre\n\n## Lecture\nLa marge progresse.")
    assert drop_empty_headings("## Lecture\nLa marge progresse.") == "## Lecture\nLa marge progresse."


def test_structural_headings_are_allowed_but_factual_headings_require_evidence():
    metrics = GenerationMetrics("mock", False, 0, 0)
    evidence = {FIRST: metadata("https://www.bea.gov/a")}
    aliases = {"E1": FIRST}
    assert validate_web_text("## Risk Factors\nClaim. [E1]", evidence, metrics, aliases) == (
        f"## Risk Factors\nClaim. {marker(FIRST)}")
    assert validate_web_text("**Résumé**\nClaim. [E1]", evidence, metrics, aliases)
    assert validate_web_text("Risk Factors\n---\nClaim. [E1]", evidence, metrics, aliases)
    stripped = validate_web_text("GDP rose 4.3%\n---\nClaim. [E1]", evidence, metrics, aliases)
    assert f"Claim. {marker(FIRST)}" in stripped
    assert "4.3%" not in stripped
    stripped = validate_web_text("## GDP rose 4.3%\nClaim. [E1]", evidence, metrics, aliases)
    assert stripped.startswith(f"Claim. {marker(FIRST)}")
    assert "4.3%" not in stripped
    stripped = validate_web_text("## Revenue 12\nClaim. [E1]", evidence, metrics, aliases)
    assert stripped.startswith(f"Claim. {marker(FIRST)}")
    assert "Revenue 12" not in stripped
    assert validate_web_text("## Item 1A. Risk Factors\nClaim. [E1]", evidence, metrics, aliases)
    cited_heading = validate_web_text("## GDP rose 4.3% [E1]", evidence, metrics, aliases)
    assert cited_heading is None or "4.3%" not in cited_heading
    assert validate_web_text("## Risk Factors\nClaim. [E2]", evidence, metrics, aliases) is None
    assert validate_web_text("## Risk Factors", evidence, metrics, aliases) is None


def test_citations_may_appear_inside_a_sentence():
    metrics = GenerationMetrics("mock", False, 0, 0)
    evidence = {FIRST: {**metadata("https://www.bea.gov/a"), "_numbers": document_numbers("Growth was 4%.")}}
    aliases = {"E1": FIRST}
    validated = validate_web_text("Growth was 4% [E1] according to the release.", evidence, metrics, aliases)
    assert validated == f"Growth was 4% {marker(FIRST)} according to the release."


def test_inline_anchors_validate_each_sentence_and_its_own_numbers():
    metrics = GenerationMetrics("mock", False, 0, 0)
    evidence = {
        FIRST: {**metadata("https://www.bea.gov/a"), "_numbers": document_numbers("Growth was 4%.")},
        SECOND: {**metadata("https://www.bea.gov/b"), "_numbers": document_numbers("Growth was 2%.")},
    }
    aliases = {"E1": FIRST, "E2": SECOND}
    assert validate_web_text("Growth was 4%. [E1] Then it was 2% [E2].", evidence, metrics, aliases)
    assert validate_web_text("Growth was 2%. [E1] Then it was 4% [E2].", evidence, metrics, aliases) is None
    assert metrics.citation_stats["reason"] == "unsupported_number"
    assert validate_web_text("Growth was 4%. [E1] It doubled overnight.", evidence, metrics, aliases) == (
        f"Growth was 4%. {marker(FIRST)} It doubled overnight.")


def test_document_prose_may_omit_citations_on_framing_lines():
    metrics = GenerationMetrics("mock", False, 0, 0)
    evidence = {FIRST: {**metadata("https://www.bea.gov/a"), "type": "sec_filing_document",
                        "_numbers": document_numbers("Revenue was 10.")}}
    aliases = {"E1": FIRST}
    assert validate_web_text("Overview of the filing.\nRevenue was 10. [E1]", evidence, metrics, aliases,
                             allow_uncited_prose=True)
    assert validate_web_text("Revenue was 10.\nThis is interpretation.", evidence, metrics, aliases,
                             allow_uncited_prose=True) is None
    assert repair_citations("Revenue was 10. This is interpretation.", evidence, aliases) is None
    assert validate_web_text("Revenue was 10. This is interpretation.", evidence, metrics, aliases,
                             allow_uncited_prose=True) is None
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


def test_repairable_alias_forms_resolve_without_inventing_citations():
    metrics = GenerationMetrics("mock", False, 0, 0)
    evidence = {
        FIRST: {**metadata("https://www.bea.gov/a"), "_numbers": document_numbers("Growth was 4%.")},
        SECOND: {**metadata("https://www.bea.gov/b"), "_numbers": document_numbers("Growth was 2%.")},
    }
    aliases = {"E1": FIRST, "E2": SECOND}
    grouped = validate_web_text("Growth was 4% and later 2% [E1, E2].", evidence, metrics, aliases)
    assert grouped == f"Growth was 4% and later 2% {marker(FIRST)} {marker(SECOND)}."
    assert validate_web_text("Growth was 4% [e1].", evidence, metrics, aliases)
    assert validate_web_text("Growth was 4% (E1).", evidence, metrics, aliases)
    heading = validate_web_text("## Risques du 10-K 2026\nGrowth was 4%. [E1]", evidence, metrics, aliases)
    assert heading == f"## Risques du 10-K 2026\nGrowth was 4%. {marker(FIRST)}"
    assert validate_web_text("The 2026 10-K describes competition.\nGrowth was 4%. [E1]", evidence, metrics,
                             aliases, allow_uncited_prose=True)
    assert normalize_citation_aliases("See [E1, E2] and [e1].") == "See [E1] [E2] and [E1]."
    assert repair_citations("Growth was 4%.", evidence, aliases) is None
    assert validate_web_text("Growth was 9%. [E1]", evidence, metrics, aliases) is None
    assert metrics.citation_stats["reason"] == "unsupported_number"


def test_published_filing_keeps_at_most_fifteen_passages():
    metrics = GenerationMetrics("mock", False, 0, 0)
    version = "d" * 64
    evidence = {}
    markers = []
    for index in range(16):
        identifier = f"sec-edgar:{index:064x}"
        evidence[identifier] = {
            "sourceId": "sec-edgar", "sourceName": "SEC EDGAR", "provider": "SEC_EDGAR",
            "type": "sec_filing_document", "title": "MSFT · 10-K · 2026-06-30",
            "url": "https://www.sec.gov/Archives/edgar/data/1/a.htm",
            "documentIdentifier": "0000000000-26-000001", "publicationDate": "2026-07-30",
            "passage": {"evidenceId": identifier, "chunkId": f"{index:064x}", "documentVersion": version,
                        "section": "Item 1A"},
        }
        markers.append(marker(identifier))
    published = publish_citations("Risks. " + " ".join(markers), evidence, metrics)
    assert "[1](#sapio-cite-1)" in published
    assert metrics.citations[0].passages is not None
    assert len(metrics.citations[0].passages) == 15
    assert metrics.citation_stats["valid"] == 16
    unknown = dict(evidence)
    unknown.pop(next(iter(unknown)))
    assert validate_web_text("Risks. " + " ".join(markers), unknown, metrics) is None
    assert metrics.citation_stats.get("reason") == "unknown_reference"


def test_failure_sources_publish_as_numbered_markers():
    metrics = GenerationMetrics("mock", False, 0, 0)
    evidence = {FIRST: metadata("https://www.bea.gov/a")}
    published = publish_citations(
        "Je n’ai pas pu vérifier une synthèse à partir des sources disponibles (unsupported_format).\n\n"
        f"Sources consultées {marker(FIRST)}",
        evidence, metrics)
    assert "[[cite:" not in published
    assert "[1](#sapio-cite-1)" in published
    assert metrics.citations[0].number == 1


def test_markdown_structure_dates_and_document_labels_are_not_financial_figures():
    metrics = GenerationMetrics("mock", False, 0, 0)
    evidence = {FIRST: {**metadata("https://www.bea.gov/a"), "_numbers": document_numbers("Competition is intense.")}}
    aliases = {"E1": FIRST}
    text = (
        "# Risks in the latest 10-K (year ended 30 June 2026)\n\n"
        "## 1. Competition\n"
        "The filing describes intense competition. [E1]\n\n"
        "- Demand is hard to forecast. [E1]\n"
        "1. Capacity can be constrained. [E1]\n\n"
        "| Topic | Source |\n| --- | --- |\n| Item 1A | [E1] |\n"
    )
    validated = validate_web_text(text, evidence, metrics, aliases)
    assert validated is not None
    assert "# Risks in the latest 10-K (year ended 30 June 2026)" in validated
    assert "## 1. Competition" in validated
    assert "- Demand is hard to forecast." in validated
    assert "1. Capacity can be constrained." in validated
    assert "| Item 1A |" in validated
    published = publish_citations(validated, evidence, metrics)
    assert "[1](#sapio-cite-1)" in published
    invented = validate_web_text(text + "\nRevenue was 999. [E1]", evidence, metrics, aliases)
    assert invented is not None
    assert "999" not in invented
    assert "intense competition" in invented
    labeled = validate_web_text(
        "Revenue was 10. [E1]",
        {FIRST: {**metadata("https://www.bea.gov/a"), "_excerpt": "The latest 10-K describes competition."}},
        metrics, aliases)
    assert labeled is None
    assert validate_web_text(text + "\nUnknown. [E9]", evidence, metrics, aliases) is None
    assert metrics.citation_stats["reason"] == "unknown_reference"


def test_saved_microsoft_diagnostic_draft_and_synthesis_can_publish():
    import json
    from pathlib import Path

    path = Path.home() / ".sapio/citation-diagnostic/ad512967-e7fa-4d7a-90ae-c40713761485.json"
    if not path.exists():
        pytest.skip("local Microsoft diagnostic is not on this machine")
    data = json.loads(path.read_text())
    labels = sorted({item["label"] for report in (data["draft_report"], data["synthesis_report"])
                     for item in report["recognized"]}, key=lambda label: int(label[1:]))
    aliases = {label: f"sec-edgar:{index:064x}" for index, label in enumerate(labels, 1)}
    evidence = {identifier: {
        **metadata("https://www.sec.gov/Archives/edgar/data/1/a.htm"),
        "sourceId": "sec-edgar", "type": "sec_filing_document",
        "_excerpt": "The filing describes competition, capacity, cybersecurity and regulation.",
        "_numbers": set(),
    } for identifier in aliases.values()}
    for name in ("draft", "synthesis"):
        metrics = GenerationMetrics("replay", False, 0, 0)
        validated = validate_web_text(data[name], evidence, metrics, aliases, allow_uncited_prose=True)
        assert validated is not None, metrics.citation_stats
        published = publish_citations(validated, evidence, metrics)
        assert published.startswith("# ")
        assert "## " in published
        assert "[1](#sapio-cite-1)" in published
        assert "[[cite:" not in published
        assert "unsupported_format" not in published
    metrics = GenerationMetrics("replay", False, 0, 0)
    invented = validate_web_text(
        data["draft"] + "\n\nRevenue was 999. [E1]", evidence, metrics, aliases, allow_uncited_prose=True)
    assert invented is not None
    assert "999" not in invented
    assert "Principaux risques" in invented
    metrics = GenerationMetrics("replay", False, 0, 0)
    assert validate_web_text(data["draft"] + " [E99]", evidence, metrics, aliases) is None
    assert metrics.citation_stats["reason"] == "unknown_reference"
