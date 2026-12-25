import asyncio
import json

import httpx
import pytest
from pydantic import SecretStr

from app.core.config import Settings
from app.services.embedding_service import QUERY_INSTRUCTION
from app.services.reranking import DeepInfraReranker, RerankedRetriever, create_reranker
from app.services.retrieval import RetrievalHit


KEY = SecretStr("test-deepinfra-key")


def settings(**overrides):
    values = dict(reranker_provider="deepinfra", sapio_document_reranking_enabled=True, deepinfra_api_key=KEY)
    values.update(overrides)
    return Settings(**values)


def hit(index):
    return RetrievalHit.model_validate({
        "chunkId": str(index), "content": f"passage {index}", "distance": 0.3,
        "similarity": 0.7, "rrfScore": 0.03,
        "provenance": {
            "documentId": "document", "documentVersion": "version", "sourceId": "sapios-learn",
            "chunkIndex": index, "document": {"origin": {"format": "learn"}}, "chunk": {},
        },
    })


def test_deepinfra_reranker_posts_native_contract_and_keeps_document_order():
    def respond(request):
        payload = json.loads(request.content)
        assert str(request.url) == "https://api.deepinfra.com/v1/inference/Qwen/Qwen3-Reranker-0.6B"
        assert payload == {
            "queries": ["buyback"],
            "documents": ["passage 0", "passage 1"],
            "instruction": QUERY_INSTRUCTION,
        }
        return httpx.Response(200, json={"scores": [0.1, 0.9], "input_tokens": 12})

    reranker = DeepInfraReranker(settings(), transport=httpx.MockTransport(respond))
    assert asyncio.run(reranker.score("buyback", ["passage 0", "passage 1"])) == [0.1, 0.9]
    asyncio.run(reranker.aclose())


@pytest.mark.parametrize("payload", [
    {"scores": [0.2]},
    {"scores": [0.2, 1.4]},
    {"scores": [0.2, float("nan")]},
    {"scores": "nope"},
])
def test_invalid_deepinfra_rerank_scores_are_rejected(payload):
    reranker = DeepInfraReranker(
        settings(), transport=httpx.MockTransport(lambda _: httpx.Response(200, json=payload)),
    )
    with pytest.raises((ValueError, RuntimeError)):
        asyncio.run(reranker.score("query", ["a", "b"]))


def test_deepinfra_rerank_http_errors_do_not_leak_details():
    reranker = DeepInfraReranker(
        settings(),
        transport=httpx.MockTransport(lambda _: httpx.Response(429, json={"error": "billed-limit"})),
    )
    with pytest.raises(RuntimeError, match="Reranker provider failed") as error:
        asyncio.run(reranker.score("query", ["a"]))
    assert "billed-limit" not in str(error.value)


@pytest.mark.anyio
async def test_failed_deepinfra_rerank_falls_back_to_hybrid_order():
    class Hybrid:
        hits = tuple(hit(i) for i in range(12))

        async def retrieve(self, query, *, owner_id, top_k, filters):
            return self.hits

    class Broken:
        async def score(self, query, passages):
            raise RuntimeError("Reranker provider failed")

    run = await RerankedRetriever(Hybrid(), Broken()).rank_candidates("query")
    assert run.ranked == Hybrid.hits and run.fallback_reason == "error"


def test_local_reranker_remains_the_default_factory():
    reranker = create_reranker(Settings(sapio_document_reranking_enabled=True))
    assert type(reranker).__name__ == "QwenReranker"


def test_deepinfra_reranker_requires_an_api_key():
    with pytest.raises(ValueError, match="DEEPINFRA_API_KEY"):
        Settings(reranker_provider="deepinfra")
