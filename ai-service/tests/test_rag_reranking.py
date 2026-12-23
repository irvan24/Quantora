import asyncio
from threading import Event

import pytest

from app.core.config import Settings
from app.services.reranking import QwenReranker, RerankedRetriever, RerankerBusyError
from app.services.retrieval import RetrievalHit


def hit(index):
    return RetrievalHit.model_validate({
        "chunkId": str(index), "content": f"passage {index}", "distance": 0.3,
        "similarity": 0.7, "rrfScore": 0.03,
        "provenance": {
            "documentId": "document", "documentVersion": "version", "sourceId": "sec-edgar",
            "chunkIndex": index, "document": {"origin": {"ticker": "NVDA"}}, "chunk": {},
        },
    })


class Hybrid:
    hits = tuple(hit(i) for i in range(12))

    async def retrieve(self, query, *, owner_id, top_k, filters):
        assert query == "buyback"
        assert owner_id == 42 and top_k == 12 and filters == {"ticker": "NVDA"}
        return self.hits


@pytest.mark.anyio
async def test_reranker_only_reorders_authorized_candidates_and_returns_five():
    class Scores:
        async def score(self, query, passages):
            assert query == "buyback"
            assert passages == [hit.content for hit in Hybrid.hits]
            return [0] * 10 + [0.8, 0.8]

    retriever = RerankedRetriever(Hybrid(), Scores())
    hits = await retriever.retrieve("buyback", owner_id=42, filters={"ticker": "NVDA"}, top_k=32)
    assert hits == (Hybrid.hits[10], Hybrid.hits[11], *Hybrid.hits[:3])
    assert hits[0] is Hybrid.hits[10]


@pytest.mark.anyio
@pytest.mark.parametrize("reason", ["timeout", "error", "busy"])
async def test_failed_reranker_returns_hybrid_order_and_reports_fallback(reason, caplog):
    class Failing:
        async def score(self, query, passages):
            if reason == "timeout":
                raise TimeoutError()
            if reason == "busy":
                raise RerankerBusyError()
            return [float("nan")] * len(passages)

    retriever = RerankedRetriever(Hybrid(), Failing())
    options = {"owner_id": 42, "filters": {"ticker": "NVDA"}}
    run = await retriever.rank_candidates("buyback", **options)
    assert run.ranked == Hybrid.hits and run.fallback_reason == reason
    assert await retriever.retrieve("buyback", **options) == Hybrid.hits[:5]
    assert f"fell back to hybrid order ({reason})" in caplog.text
    assert "buyback" not in caplog.text


@pytest.mark.anyio
async def test_timed_out_inference_keeps_its_slot_until_the_worker_exits(monkeypatch):
    started, finish = Event(), Event()
    adapter = QwenReranker(Settings(reranker_timeout_seconds=0.1, reranker_max_concurrency=1))
    assert adapter._model is None

    def predict(query, passages):
        started.set()
        assert finish.wait(3)
        return [0.5]

    monkeypatch.setattr(adapter, "_predict", predict)
    try:
        with pytest.raises(TimeoutError):
            await adapter.score("query", ["passage"])
        assert started.is_set()
        with pytest.raises(RerankerBusyError):
            await adapter.score("query", ["passage"])
    finally:
        finish.set()
    async with asyncio.timeout(1):
        while adapter._slots.locked():
            await asyncio.sleep(0)
    assert await adapter.score("query", ["passage"]) == [0.5]
