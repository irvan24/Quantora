import asyncio
import json
from math import sqrt

import httpx
import pytest
from pydantic import SecretStr

from app.core.config import Settings
from app.services.embedding_service import (
    PREPROCESSING_VERSION,
    QUERY_INSTRUCTION,
    EmbeddingProviderError,
    EmbeddingService,
    EmbeddingTimeoutError,
)


KEY = SecretStr("test-deepinfra-key")


def settings(**overrides):
    values = dict(embedding_provider="deepinfra", deepinfra_api_key=KEY, embedding_batch_size=2,
                  embedding_model_revision="deepinfra-test-revision")
    values.update(overrides)
    return Settings(**values)


def test_deepinfra_embeddings_keep_query_instruction_order_and_unit_length():
    calls = []

    def respond(request):
        payload = json.loads(request.content)
        assert str(request.url) == "https://api.deepinfra.com/v1/openai/embeddings"
        assert request.headers["authorization"] == "Bearer test-deepinfra-key"
        assert payload["model"] == "Qwen/Qwen3-Embedding-0.6B"
        assert payload["dimensions"] == 1024 and payload["encoding_format"] == "float"
        calls.append(payload["input"])
        data = []
        for index, text in enumerate(reversed(payload["input"])):
            vector = [0.0] * 1024
            vector[0] = float(len(text))
            vector[1] = 1.0
            data.append({"index": len(payload["input"]) - 1 - index, "embedding": vector})
        return httpx.Response(200, json={"data": data})

    service = EmbeddingService.from_settings(settings(), transport=httpx.MockTransport(respond))

    async def run():
        query = await service.embed_query(" Cash flows? ")
        assert query.identity.provider == "deepinfra"
        assert query.identity.model == "Qwen/Qwen3-Embedding-0.6B"
        assert query.identity.preprocessing_version == PREPROCESSING_VERSION
        assert query.identity.dimensions == 1024
        assert abs(sqrt(sum(value * value for value in query.vector)) - 1) < 1e-9
        items = await service.embed_documents(["First", "Second", "Third"])
        assert [round(item.vector[0] / item.vector[1], 5) for item in items] == [5.0, 6.0, 5.0]
        await service.aclose()

    asyncio.run(run())
    assert calls == [[f"Instruct: {QUERY_INSTRUCTION}\nQuery: Cash flows?"], ["First", "Second"], ["Third"]]


def test_ollama_and_deepinfra_identities_are_not_interchangeable():
    ollama = EmbeddingService.from_ollama(Settings(embedding_model_revision="ollama-digest"))
    deepinfra = EmbeddingService.from_deepinfra(settings())
    assert ollama.identity.provider != deepinfra.identity.provider
    assert ollama.identity.model != deepinfra.identity.model
    assert ollama.identity.model_revision != deepinfra.identity.model_revision
    asyncio.run(deepinfra.aclose())


def test_public_demo_production_requires_deepinfra_retrieval():
    key = SecretStr("a" * 32)
    with pytest.raises(ValueError, match="DeepInfra embeddings"):
        Settings(sapio_public_demo=True, sapio_chat_service_key=key, sapio_document_search_enabled=True,
                 llm_provider="deepinfra", deepinfra_api_key=KEY)


@pytest.mark.parametrize("payload", [
    {"data": []},
    {"data": [{"index": 0, "embedding": [0.1] * 8}]},
    {"data": [{"index": 0, "embedding": [0.0] * 1024}]},
    {"data": [{"index": 1, "embedding": [0.1] * 1024}]},
])
def test_invalid_deepinfra_embeddings_are_rejected(payload):
    service = EmbeddingService.from_deepinfra(
        settings(), transport=httpx.MockTransport(lambda _: httpx.Response(200, json=payload)),
    )
    with pytest.raises(EmbeddingProviderError):
        asyncio.run(service.embed_documents(["Text"]))


def test_deepinfra_embedding_errors_hide_provider_details():
    service = EmbeddingService.from_deepinfra(
        settings(),
        transport=httpx.MockTransport(lambda _: httpx.Response(503, json={"error": "secret-quota"})),
    )
    with pytest.raises(EmbeddingProviderError) as error:
        asyncio.run(service.embed_documents(["Text"]))
    assert "secret-quota" not in str(error.value)


def test_deepinfra_embedding_timeout():
    async def stall(_):
        await asyncio.Future()

    service = EmbeddingService.from_deepinfra(
        settings(embedding_timeout_seconds=0.01), transport=httpx.MockTransport(stall),
    )
    with pytest.raises(EmbeddingTimeoutError):
        asyncio.run(service.embed_query("Question"))


def test_deepinfra_embeddings_require_an_api_key():
    with pytest.raises(ValueError, match="DEEPINFRA_API_KEY"):
        Settings(embedding_provider="deepinfra")
