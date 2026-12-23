from app.services.chat_service import ChatService
from app.services.citations import financial_metadata, publish_citations
from app.services.financial_provenance import attach_financial_provenance
from app.workflows.deep_research.research import financial_observations
from app.core.telemetry import GenerationMetrics


def record():
    filings = [
        {"accession": accession, "form": "10-Q", "filed": filed,
         "concept": "us-gaap:NetCashProvidedByUsedInOperatingActivities", "unit": "USD",
         "start": "2025-01-01", "end": end,
         "url": f"https://www.sec.gov/Archives/edgar/data/320193/{accession.replace('-', '')}/aapl.htm"}
        for accession, filed, end in [
            ("0000320193-25-000050", "2025-07-26", "2025-06-30"),
            ("0000320193-25-000030", "2025-04-25", "2025-03-31"),
        ]
    ]
    return {"provider": "SEC_EDGAR", "status": "available", "retrievedAt": "2025-07-27T00:00:00Z",
            "data": {"symbol": "AAPL", "period": "quarterly", "listing": {"name": "Apple Inc.", "exchange": "NASDAQ",
                     "currency": "USD", "cik": "0000320193"},
                     "facts": [{"metric": "operating_cash_flow", "currency": "USD", "scale": 1, "unit": "currency",
                                "fiscalYear": "2025", "fiscalPeriod": "Q2", "periodEnd": "2025-06-30",
                                "value": "20000000000", "status": "available", "origin": "derived", "filings": filings}]}}


def test_standard_chat_and_deep_research_share_sec_evidence():
    result = attach_financial_provenance(record())
    evidence = financial_metadata([result], [])
    identifier = next(iter(evidence))
    assert identifier.startswith("sec-edgar:")
    assert financial_observations(result, {"id": "test"})[0]["sources"] == evidence
    rendered = ChatService._render_financial([result], False, evidence)
    metrics = GenerationMetrics("sec-financial-test", False, 0, 0)
    assert "[1](#sapio-cite-1)" in publish_citations(rendered, evidence, metrics)
    assert metrics.evidence_ledger[identifier]["role"] == "cited"
    citation = metrics.citations[0]
    assert citation.provider == "SEC_EDGAR"
    assert citation.documentIdentifier == "0000320193-25-000050"
    assert len(citation.observations[0].filings) == 2
    assert "subtracting" in citation.observations[0].methodology


def test_rejects_unverified_filing_path_and_does_not_render_numeric_value():
    result = record()
    result["data"]["facts"][0]["filings"][0]["url"] = "https://www.sec.gov/Archives/edgar/data/999/000032019325000050/aapl.htm"
    result = attach_financial_provenance(result)
    assert result["status"] == "missing_metric"
    assert result["data"]["facts"][0]["value"] is None
    assert financial_metadata([result], []) == {}
    assert financial_observations(result, {"id": "test"}) == []
