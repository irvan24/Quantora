import asyncio
import json

from app.clients.financial_client import financial_client
from app.core.telemetry import GenerationMetrics
from app.tools import filings


def test_retrieve_keeps_long_topic_passages_not_only_cover(monkeypatch):
    cover = "SECURITIES AND EXCHANGE COMMISSION"
    body = ("Comparable restaurant traffic declined in the second half while average check increased. " * 15)[:1100]
    row = dict(symbol="MCD", company="Example", form="10-K", accession="0000000042-25-000004",
               cik="0000000042", document="annual.htm", periodEnd="2025-12-31", filed="2026-02-24",
               url="https://www.sec.gov/Archives/edgar/data/42/000000004225000004/annual.htm")

    async def fetch(name, args, metrics):
        assert name == "inspect_filing"
        assert args["symbol"] == "MCD"
        return {"provider": "SEC_EDGAR", "retrievedAt": "2026-02-24T10:00:00Z",
                "data": {"filings": [row], "sections": ["Item 7"],
                         "passages": [{"section": "Cover", "text": cover},
                                      {"section": "Item 7", "text": body}]}}

    monkeypatch.setattr(financial_client, "http", object())
    monkeypatch.setattr(financial_client, "read", fetch)
    metrics = GenerationMetrics("mock", False, 0, 0)
    entries, info = asyncio.run(filings.retrieve(
        {"symbol": "$MCD", "form": "10-K", "mode": "read", "query": "trafic"}, metrics, set(), ("MCD",)))
    excerpts = [item["excerpt"] for _, _, item in entries]
    assert info["status"] == "available"
    assert any("traffic" in text for text in excerpts)
    assert all(len(json.dumps(item, ensure_ascii=False)) <= 4000 for _, _, item in entries)


def test_clip_excerpt_does_not_split_a_figure():
    from app.tools.filings import _clip_excerpt

    text = ("Revenue discussion. " * 40) + "Net sales were 159400000000 dollars. " + ("tail " * 40)
    clipped = _clip_excerpt(text, limit=text.index("159400000000") + 6)
    assert "159400" not in clipped
    assert "159400000000" not in clipped
    spaced = ("Revenue discussion. " * 40) + "Net sales were 159 400 000 dollars. " + ("tail " * 40)
    clipped_spaced = _clip_excerpt(spaced, limit=spaced.index("159 400 000") + 5)
    assert "159 400 000" not in clipped_spaced
    assert not clipped_spaced.endswith("159")
