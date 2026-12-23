import json

import httpx
import pytest

from app.clients.rag_storage import RagStorageClient, RagStorageError
from app.services.embedding_service import Embedding, EmbeddingIdentity
from app.services.retrieval import HybridRetriever, SemanticRetriever
from test_document_ingestion import ingest_html


@pytest.mark.anyio
async def test_retriever_embeds_query_and_forwards_scoped_search():
    key = "test-key-" * 4
    identity = EmbeddingIdentity("independent-provider", "model", 1024, "preprocessing", "revision")

    class Embedder:
        async def embed_query(self, query):
            assert query == "What was the revenue?"
            return Embedding((0.25,) * 1024, identity)

    def backend(request):
        assert request.url.path == "/internal/ai/rag/search"
        assert request.headers["X-Rag-Storage-Service-Key"] == key
        body = json.loads(request.content)
        assert body["owner_id"] == 42
        assert body["top_k"] == 1
        assert body["filters"] == {"source_id": "sec-edgar"}
        assert body["embedding"] == {
            "provider": "independent-provider", "model": "model", "dimensions": 1024,
            "preprocessing_version": "preprocessing", "model_revision": "revision",
        }
        assert body["vector"] == [0.25] * 1024
        return httpx.Response(200, json=[{
            "chunkId": "chunk", "content": "Revenue was $20 million.",
            "distance": 0.1, "similarity": 0.9,
            "provenance": {
                "documentId": "document", "documentVersion": "version", "sourceId": "sec-edgar",
                "chunkIndex": 0, "document": {"canonical_url": "https://sec.gov/filing"},
                "chunk": {"locator": "revenue"},
            },
        }])

    async with httpx.AsyncClient(base_url="http://backend", transport=httpx.MockTransport(backend)) as http:
        retriever = SemanticRetriever(Embedder(), RagStorageClient(http, key))
        hit, = await retriever.retrieve("What was the revenue?", owner_id=42, top_k=1,
                                        filters={"source_id": "sec-edgar"})
    assert hit.content == "Revenue was $20 million."
    assert hit.similarity == 0.9
    assert hit.provenance.document_version == "version"
    assert hit.provenance.chunk["locator"] == "revenue"


@pytest.mark.anyio
async def test_activation_forwards_complete_count_and_redacts_errors():
    result = ingest_html()
    identity = EmbeddingIdentity("provider", "model", 1024, "preprocessing", "revision")

    def backend(request):
        assert request.url.path == "/internal/ai/rag/activate"
        body = json.loads(request.content)
        assert body["owner_id"] == 42
        assert body["document_id"] == result.document.id
        assert body["document_version"] == result.document.version
        assert body["expected_chunk_count"] == len(result.chunks)
        assert body["embedding"]["model_revision"] == "revision"
        return httpx.Response(409, text="private data")

    async with httpx.AsyncClient(base_url="http://backend", transport=httpx.MockTransport(backend)) as http:
        with pytest.raises(RagStorageError, match=r"^RAG activate failed \(HTTP 409\)$"):
            await RagStorageClient(http, "test-key-" * 4).activate(
                result.document, identity, owner_id=42, expected_chunk_count=len(result.chunks),
            )


@pytest.mark.anyio
async def test_hybrid_forwards_raw_query_and_keeps_fusion_score_separate():
    identity = EmbeddingIdentity("provider", "model", 1024, "preprocessing", "revision")
    query = "What drove NVIDIA's FY2026 margin decline?"

    class Embedder:
        async def embed_query(self, text):
            assert text == query
            return Embedding((0.25,) * 1024, identity)

    def backend(request):
        body = json.loads(request.content)
        assert request.url.path == "/internal/ai/rag/search"
        assert body["mode"] == "hybrid"
        assert body["query"] == query
        assert body["filters"] == {"ticker": "NVDA"}
        return httpx.Response(200, json=[{
            "chunkId": "chunk", "content": "Margin discussion.",
            "distance": 0.3, "similarity": 0.7, "rrfScore": 0.03,
            "provenance": {
                "documentId": "document", "documentVersion": "version", "sourceId": "sec-edgar",
                "chunkIndex": 0, "document": {"origin": {"ticker": "NVDA"}}, "chunk": {},
            },
        }])

    async with httpx.AsyncClient(base_url="http://backend", transport=httpx.MockTransport(backend)) as http:
        retriever = HybridRetriever(Embedder(), RagStorageClient(http, "test-key-" * 4))
        hit, = await retriever.retrieve(query, filters={"ticker": "NVDA"})
    assert hit.similarity == 0.7
    assert hit.rrf_score == 0.03
