import asyncio
import json

import httpx
import pytest

from app.core.config import Settings
from app.ingestion.models import Chunk
from app.services.embedding_service import (
    PREPROCESSING_VERSION,
    QUERY_INSTRUCTION,
    EmbeddingIdentity,
    EmbeddingInputError,
    EmbeddingProviderError,
    EmbeddingService,
    EmbeddingTimeoutError,
)


def test_langchain_ollama_payload_query_instruction_and_ordered_batches():
    calls = []

    def respond(request):
        payload = json.loads(request.content)
        assert request.url == "http://embedding.test:11434/api/embed"
        assert payload["model"] == "qwen3-embedding:0.6b"
        assert payload["dimensions"] == 2 and payload["options"]["num_ctx"] == 512
        assert payload["truncate"] is False
        assert int(request.headers["content-length"]) == len(request.content)
        calls.append(payload["input"])
        return httpx.Response(200, json={"model": payload["model"],
                                         "embeddings": [[len(text), 1.0] for text in payload["input"]]})

    settings = Settings(embedding_dimensions=2, embedding_batch_size=2, embedding_max_input_tokens=512,
                        embedding_base_url="http://embedding.test:11434", embedding_model_revision="test-revision")
    service = EmbeddingService.from_ollama(settings, transport=httpx.MockTransport(respond))
    chunk = Chunk(id="first", document_id="doc", document_version="v1", index=0, text="   Report  ",
                  content_hash="hash", token_count=1, overlap_tokens=0, kind="text", section=(), page=None,
                  locator=None, source_id="sec-edgar", canonical_url=None)

    async def run():
        query = await service.embed_query(" Cash flows? ")
        assert query.identity.model_revision == "test-revision"
        assert query.identity.preprocessing_version == PREPROCESSING_VERSION
        items = await service.embed_documents([chunk, "Second", "Third"])
        assert [item.chunk_id for item in items] == ["first", None, None]
        assert [item.vector[0] for item in items] == [len(chunk.text), 6, 5]
        assert await service.embed_documents([]) == []

    asyncio.run(run())
    assert calls == [[f"Instruct: {QUERY_INSTRUCTION}\nQuery: Cash flows?"],
                     ["   Report  ", "Second"], ["Third"]]


@pytest.mark.parametrize("vectors", [[], [[0.0]], [[0.0, 0.0]], [[0.0, float("nan")]], [[0.0, float("inf")]]])
def test_rejects_invalid_vectors_from_replaceable_provider(vectors):
    class Provider:
        async def aembed_documents(self, texts):
            return vectors

    service = EmbeddingService(Provider(), EmbeddingIdentity("test", "model", 2, PREPROCESSING_VERSION), Settings())
    with pytest.raises(EmbeddingProviderError):
        asyncio.run(service.embed_query("Question"))


def test_invalid_input_is_rejected_before_first_batch():
    def unexpected(_):
        pytest.fail("No input should reach Ollama")

    service = EmbeddingService.from_ollama(
        Settings(embedding_batch_size=1, embedding_max_input_bytes=512),
        transport=httpx.MockTransport(unexpected),
    )
    for documents in (["good", " "], ["good", "é" * 300], ["\0"]):
        with pytest.raises(EmbeddingInputError):
            asyncio.run(service.embed_documents(documents))
    with pytest.raises(EmbeddingInputError):
        asyncio.run(service.embed_query("x" * 500))  # The instruction counts toward the limit.


@pytest.mark.parametrize(("status", "detail", "expected"), [
    (400, "input length exceeds maximum context length", EmbeddingInputError),
    (404, "model unavailable: sensitive-detail", EmbeddingProviderError),
])
def test_provider_errors_are_classified_without_returning_raw_details(status, detail, expected):
    service = EmbeddingService.from_ollama(
        Settings(), transport=httpx.MockTransport(lambda _: httpx.Response(status, json={"error": detail})),
    )
    with pytest.raises(expected) as error:
        asyncio.run(service.embed_documents(["Text"]))
    assert detail not in str(error.value)


def test_timeout_and_cancellation_propagation():
    async def stall(_):
        await asyncio.Future()

    async def run():
        service = EmbeddingService.from_ollama(Settings(embedding_timeout_seconds=0.01),
                                              transport=httpx.MockTransport(stall))
        with pytest.raises(EmbeddingTimeoutError):
            await service.embed_query("Question")
        task = asyncio.create_task(service.embed_query("Question"))
        task.cancel()
        with pytest.raises(asyncio.CancelledError):
            await task

    asyncio.run(run())
