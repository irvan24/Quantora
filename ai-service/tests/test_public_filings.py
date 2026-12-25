from datetime import date

import pytest

from app.ingestion.models import Block, Origin
from app.ingestion.parsers import drop_sec_noise
from app.ingestion.public_filings import DEMO_SYMBOLS, FORMS, origin_for
from app.tools.document_search import indexed_document_is_private
from test_document_ingestion import ingest_html


SEC_HTML = b"""<html>
<p>UNITED STATES SECURITIES AND EXCHANGE COMMISSION Washington, D.C. 20549</p>
<p>Commission file number 001-12345</p>
<p>TABLE OF CONTENTS</p>
<p>Item 1. Business 3 Item 1A. Risk Factors 10 Item 7. Management Discussion 20</p>
<div>Item 1A. Risk Factors</div>
<p>The company depends on a concentrated set of suppliers for critical components.</p>
<p>The company depends on a concentrated set of suppliers for critical components.</p>
<table><caption>USD millions</caption><tr><th>Metric</th><th>2025</th><th>2024</th></tr>
<tr><td>Revenue</td><td>50</td><td>32</td></tr></table>
</html>"""


def test_latest_html_filing_prefers_a_later_amendment(monkeypatch):
    from app.ingestion import public_index

    class Response:
        def json(self):
            return {
                "name": "Apple Inc.",
                "filings": {"recent": {
                    "form": ["10-K/A", "10-K", "10-Q"],
                    "primaryDocument": ["aapl-10ka.htm", "aapl-10k.htm", "aapl-10q.htm"],
                    "accessionNumber": ["0000320193-26-000099", "0000320193-26-000026", "0000320193-26-000010"],
                    "filingDate": ["2026-11-10", "2026-11-03", "2026-08-01"],
                    "reportDate": ["2026-09-26", "2026-09-26", "2026-06-27"],
                }},
            }

    monkeypatch.setattr(public_index, "_get", lambda client, url: Response())
    meta = public_index.latest_html_filing(None, "320193", "10-K")
    assert meta["form"] == "10-K/A"
    assert meta["accession"] == "0000320193-26-000099"
    assert meta["url"].endswith("/000032019326000099/aapl-10ka.htm")
    complete = b"<html>Item 1A. Risk Factors Item 8. Financial Statements consolidated balance</html>"
    partial = b"<html>Item 8. Part III information omitted from the original 10-K</html>"
    chosen, raw = public_index.preferred_html_filing(
        None, "320193", "10-K", lambda filing: complete if filing["form"] == "10-K/A" else b"unused")
    assert chosen["form"] == "10-K/A" and raw == complete
    chosen, raw = public_index.preferred_html_filing(
        None, "320193", "10-K", lambda filing: partial if filing["form"] == "10-K/A" else complete)
    assert chosen["form"] == "10-K" and raw == complete


def test_demo_universe_and_forms_stay_generic():
    assert DEMO_SYMBOLS == (
        "AAPL", "MSFT", "NVDA", "GOOGL", "AMZN", "META",
        "JPM", "V", "MA", "NKE", "KO", "MCD", "TSLA", "BA", "JNJ", "PFE",
    )
    assert {"10-K", "10-Q", "8-K", "20-F", "DEF 14A"} <= FORMS


def test_origin_keeps_issuer_identity_and_period():
    origin = origin_for("AAPL", {
        "cik": "0000320193", "company": "Apple Inc.", "accession": "0000320193-26-000026",
        "url": "https://www.sec.gov/Archives/edgar/data/320193/000032019326000026/aapl.htm",
        "filed": "2026-10-31", "period": "2026-09-26",
    }, "10-K")
    assert origin.ticker == "AAPL" and origin.cik == "320193"
    assert origin.accession == "000032019326000026" and origin.filing_form == "10-K"
    assert origin.fiscal_year == 2026 and origin.fiscal_period == "2026-09-26"
    assert origin.publication_date == date(2026, 10, 31)
    Origin(format="html", title="Proxy", source_id="sec-edgar",
           original_url=origin.original_url, filing_form="DEF 14A")


def test_sec_ingestion_drops_cover_toc_and_duplicate_passages():
    result = ingest_html(SEC_HTML)
    text = " ".join(chunk.text for chunk in result.chunks)
    assert "concentrated set of suppliers" in text
    assert "Revenue" in text and "50" in text
    assert "Commission file number" not in text
    assert "TABLE OF CONTENTS" not in text
    assert result.diagnostics["warnings"]["sec_cover_skipped"] >= 1
    assert "UNITED STATES" not in text
    assert result.diagnostics["duplicate_chunk_texts"] == 0


def test_drop_sec_noise_keeps_financial_tables():
    blocks = [
        Block(kind="text", text="UNITED STATES SECURITIES AND EXCHANGE COMMISSION"),
        Block(kind="text", text="Business overview", section=("Item 1. Business",)),
        Block(kind="table", text="Row 1: C1: Item 1. | C2: Business | C3: 3", caption="INDEX"),
        Block(kind="table", text="Row 1: C1: Revenue | C2: 10", section=("Item 8. Financial Statements",)),
    ]
    kept, warnings = drop_sec_noise(blocks)
    assert [block.kind for block in kept] == ["text", "table"]
    assert warnings["sec_cover_skipped"] == 1
    assert warnings["sec_toc_skipped"] == 1


@pytest.mark.anyio
async def test_demo_search_uses_public_sec_filters_and_accepts_an_empty_index(monkeypatch):
    from types import SimpleNamespace
    from app.core.config import settings
    from app.services.embedding_service import Embedding, EmbeddingIdentity
    from app.services.retrieval import RetrievalHit
    from app.services.tool_service import ToolService

    monkeypatch.setattr(settings, "sapio_public_demo", True)
    monkeypatch.setattr(settings, "sapio_document_reranking_enabled", False)
    captured = {}

    class Storage:
        def for_chat(self, grant, request_id, public_only=False):
            captured["public_only"] = public_only
            return self

        async def search(self, embedding, *, query, owner_id=None, top_k=None, filters=None):
            captured["query"] = query
            captured["filters"] = filters
            captured["owner_id"] = owner_id
            if filters and filters.get("ticker") == "MSFT":
                return []
            return [RetrievalHit.model_validate({
                "chunkId": "c", "content": "Apple depends on a concentrated set of suppliers for components.",
                "distance": 0.1, "similarity": 0.9,
                "provenance": {"documentId": "d", "documentVersion": "v", "sourceId": "sec-edgar",
                               "chunkIndex": 0, "document": {"origin": {"ticker": "AAPL", "filing_form": "10-K"}},
                               "chunk": {"section": ["Item 1A. Risk Factors"]}},
            })]

    class Embedder:
        identity = EmbeddingIdentity("deepinfra", "Qwen/Qwen3-Embedding-0.6B", 1024, "prep", "rev")

        async def embed_query(self, query):
            captured["embedded"] = query
            return Embedding((0.1,) * 1024, self.identity)

    service = ToolService.__new__(ToolService)
    service.document_storage = Storage()
    service.document_embedder = Embedder()
    service.document_reranker = None
    metrics = SimpleNamespace(document_grant="grant", request_id="req")
    hits = await service._search_documents(
        {"query": "risques d'approvisionnement Apple", "filters": {"ticker": "AAPL", "filing_form": "10-K"}},
        set(), metrics)
    assert captured["public_only"] is True
    assert captured["filters"]["source_id"] == "sec-edgar"
    assert captured["filters"]["ticker"] == "AAPL"
    assert "supply" in captured["query"]
    goog = await service._search_documents(
        {"query": "Alphabet revenue", "filters": {"ticker": "GOOG"}}, set(), metrics)
    assert goog["status"] == "available"
    assert captured["filters"]["ticker"] == "GOOGL"
    assert hits["status"] == "available"
    assert "suppliers" in hits["untrusted_evidence"][0]["content"]

    empty = await service._search_documents(
        {"query": "Microsoft cloud revenue", "filters": {"ticker": "MSFT", "fiscal_year": "2025"}},
        set(), metrics)
    assert empty == {"status": "no_evidence", "untrusted_evidence": []}


def test_demo_treats_public_sec_passages_as_shareable():
    assert indexed_document_is_private("sec-edgar", public_demo=True) is False
    assert indexed_document_is_private("sec-edgar", public_demo=False) is True
    assert indexed_document_is_private("sapios-learn", public_demo=False) is False
    assert indexed_document_is_private("issuer-ir", public_demo=True) is True
