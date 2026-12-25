import json

import httpx
import pytest

from app.clients.rag_storage import IndexReceipt, RagStorageClient, RagStorageError
from app.services.embedding_service import Embedding, EmbeddingIdentity
from test_document_ingestion import ingest_html


@pytest.mark.anyio
async def test_index_preserves_ingestion_and_embedding_identity():
    result = ingest_html()
    chunk = result.chunks[0]
    identity = EmbeddingIdentity("ollama", "qwen3-embedding:0.6b", 1024, "v1", "sha256:test")
    embedded = Embedding((0.25,) * 1024, identity, chunk.id)
    key = "test-key-" * 4

    def backend(request):
        assert request.url.path == "/internal/ai/rag/index"
        assert request.headers["X-Rag-Storage-Service-Key"] == key
        body = json.loads(request.content)
        assert body["owner_id"] == 42 and body["storage_authorized"] is True
        assert body["document"] == result.document.model_dump(mode="json")
        assert body["chunks"][0]["chunk"] == chunk.model_dump(mode="json")
        assert body["embedding"]["model_revision"] == "sha256:test"
        assert len(body["chunks"][0]["vector"]) == 1024
        return httpx.Response(200, json={
            "documentKey": "test-key", "chunksInserted": 1, "embeddingsInserted": 1,
        })

    async with httpx.AsyncClient(base_url="http://backend", transport=httpx.MockTransport(backend)) as http:
        storage = RagStorageClient(http, key)
        with pytest.raises(ValueError, match="requires authorization"):
            await storage.index(result.document, [(chunk, embedded)], owner_id=42)
        receipt = await storage.index(result.document, [(chunk, embedded)], owner_id=42, storage_authorized=True)
        assert receipt == IndexReceipt("test-key", 1, 1)


@pytest.mark.anyio
async def test_public_sec_index_accepts_a_null_owner_and_rejects_learn_filters():
    from datetime import date
    result = ingest_html(cik="320193", accession="000032019326000026", ticker="AAPL",
                         company="Apple Inc.", filing_form="10-K", publication_date=date(2026, 10, 31),
                         fiscal_year=2026, fiscal_period="2026-09-26")
    chunk = result.chunks[0]
    identity = EmbeddingIdentity("deepinfra", "Qwen/Qwen3-Embedding-0.6B", 1024, "v1", "rev")
    embedded = Embedding((0.25,) * 1024, identity, chunk.id)
    seen = {}

    def backend(request):
        seen["owner"] = json.loads(request.content)["owner_id"]
        return httpx.Response(200, json={"documentKey": "public", "chunksInserted": 1, "embeddingsInserted": 1})

    async with httpx.AsyncClient(base_url="http://backend", transport=httpx.MockTransport(backend)) as http:
        storage = RagStorageClient(http, "test-key-" * 4)
        receipt = await storage.index(result.document, [(chunk, embedded)], owner_id=None, storage_authorized=True)
        assert receipt.document_key == "public" and seen["owner"] is None
        with pytest.raises(ValueError, match="authorized SEC HTML"):
            incomplete = ingest_html()
            await storage.index(incomplete.document, [(incomplete.chunks[0], Embedding(
                (0.25,) * 1024, identity, incomplete.chunks[0].id))], owner_id=None, storage_authorized=True)


@pytest.mark.anyio
async def test_conflict_does_not_expose_provider_response():
    result = ingest_html()
    chunk = result.chunks[0]
    embedded = Embedding((0.25,) * 1024, EmbeddingIdentity("ollama", "test", 1024, "v1", "r1"), chunk.id)

    async with httpx.AsyncClient(
        base_url="http://backend",
        transport=httpx.MockTransport(lambda _: httpx.Response(409, text="private data")),
    ) as http:
        with pytest.raises(RagStorageError, match=r"^Storage rejected the batch \(HTTP 409\)$"):
            await RagStorageClient(http, "test-key-" * 4).index(
                result.document, [(chunk, embedded)], owner_id=42, storage_authorized=True,
            )


def test_public_rag_calls_use_fail_closed_endpoints_with_scoped_grant():
    import asyncio
    import httpx

    from app.clients.rag_storage import RagStorageClient
    from app.services.embedding_service import Embedding, EmbeddingIdentity

    paths = []

    def spring(request):
        paths.append(request.url.path)
        assert request.headers["X-Document-Grant"] == "scoped-grant"
        assert request.headers["X-Request-ID"] == "request-id"
        return httpx.Response(200, json=[])

    async def run():
        async with httpx.AsyncClient(base_url="http://local", transport=httpx.MockTransport(spring)) as http:
            public = RagStorageClient(http, "test-fixture-rag-storage-key-long").for_chat(
                "scoped-grant", "request-id", public_only=True,
            )
            vector = Embedding((1.0,) * 1024, EmbeddingIdentity("ollama", "fixture", 1024, "v1", "revision"))
            assert await public.search(vector, query="bond term") == []
            assert await public.visible_passages([{"chunk_id": "chunk"}]) == set()

    asyncio.run(run())
    assert paths == ["/internal/ai/rag/public/search", "/internal/ai/rag/public/visible-passages"]
