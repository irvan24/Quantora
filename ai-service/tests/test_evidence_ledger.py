from app.core.telemetry import GenerationMetrics
from app.services.citations import publish_citations
from app.services.evidence_ledger import export, record, snapshot_allowed


def test_sec_snapshots_are_kept_and_parallel_stays_metadata_only():
    sec = dict(sourceId="sec-edgar", sourceName="SEC EDGAR", provider="SEC_EDGAR",
               type="sec_filing_document", title="JNJ · 10-K · 2025-12-28",
               url="https://www.sec.gov/Archives/edgar/data/200406/a.htm", documentIdentifier="0000200406-25-000057")
    web = dict(sourceId="bea", sourceName="BEA", provider="parallel", type="web_publication",
               title="GDP", url="https://www.bea.gov/a")
    indexed = dict(sourceId="sec-edgar", sourceName="SEC EDGAR", provider="sapios-rag", type="indexed_document",
                   title="Filing", documentIdentifier="a" * 64, passage=dict(
                       evidenceId="doc-" + "b" * 64, chunkId="c" * 64, documentVersion="d" * 64, section="Item 1"))
    assert snapshot_allowed(sec) and not snapshot_allowed(web) and not snapshot_allowed(indexed)
    metrics = GenerationMetrics("mock", False, 0, 0)
    record(metrics, "sec-edgar:" + "1" * 64, "in_context", sec, snapshot="Net sales were 88.8 billion.")
    record(metrics, "web:" + "2" * 24, "in_context", web, snapshot="must not persist")
    record(metrics, "doc-" + "b" * 64, "retrieved", indexed, snapshot="chunk text", retrieval_score=0.9)
    rows = {item["evidenceId"]: item for item in export(metrics)}
    assert rows["sec-edgar:" + "1" * 64]["snapshot"].startswith("Net sales")
    assert "snapshot" not in rows["web:" + "2" * 24]
    assert rows["doc-" + "b" * 64]["role"] == "retrieved" and "snapshot" not in rows["doc-" + "b" * 64]


def test_publish_citations_marks_cited_evidence():
    identifier = "sec-edgar:" + "3" * 64
    metadata = dict(sourceId="sec-edgar", sourceName="SEC EDGAR", provider="SEC_EDGAR",
                    type="sec_filing_document", title="KO · 10-K · 2024-12-31",
                    url="https://www.sec.gov/Archives/edgar/data/21344/a.htm", _excerpt="Volume was 33.3 billion.")
    metrics = GenerationMetrics("mock", False, 0, 0)
    record(metrics, identifier, "in_context", metadata, snapshot=metadata["_excerpt"])
    publish_citations(f"Volume rose. [[cite:{identifier}]]", {identifier: metadata}, metrics)
    cited = export(metrics)[0]
    assert cited["role"] == "cited" and cited["citationNumber"] == 1
    assert cited["relevance"].startswith("Cited in the answer")


def test_exported_section_stays_within_spring_limit():
    metadata = dict(sourceId="sec-edgar", sourceName="SEC EDGAR", provider="SEC_EDGAR",
                    type="sec_filing_document", title="MSFT · 10-K · 2026-06-30",
                    url="https://www.sec.gov/Archives/edgar/data/1/a.htm",
                    section="Item 1A. " + ("Risk " * 80))
    metrics = GenerationMetrics("mock", False, 0, 0)
    record(metrics, "sec-edgar:" + "4" * 64, "in_context", metadata, snapshot="Competition remains intense.")
    section = export(metrics)[0]["section"]
    assert len(section.encode("utf-16-le")) // 2 <= 220
    assert section.startswith("Item 1A.")
    assert "\n" not in section
