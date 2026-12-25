"""Write an explicit batch of ingested chunks and embeddings to private Spring storage."""

from collections.abc import Mapping, Sequence
from dataclasses import asdict, dataclass
import json

import httpx
from pydantic import TypeAdapter

from app.core.config import Settings
from app.ingestion.models import Chunk, Document
from app.services.embedding_service import Embedding, EmbeddingIdentity
from app.services.retrieval import RetrievalHit

_HITS = TypeAdapter(list[RetrievalHit])


class RagStorageError(Exception):
    """Storage failed without exposing document data or the credential."""


@dataclass(frozen=True)
class IndexReceipt:
    document_key: str
    chunks_inserted: int
    embeddings_inserted: int


class RagStorageClient:
    def __init__(self, http: httpx.AsyncClient, service_key: str, *, search_headers: dict[str, str] | None = None,
                 public_only: bool = False):
        if len(service_key.encode()) < 32:
            raise ValueError("A dedicated RAG storage key is required")
        self._http = http
        self._key = service_key
        self._search_headers = search_headers or {}
        self._public_only = public_only

    @classmethod
    def from_settings(cls, settings: Settings):
        secret = settings.sapio_rag_storage_service_key
        if not settings.rag_storage_base_url or not secret or len(secret.get_secret_value().encode()) < 32:
            raise ValueError("Configure the private RAG storage URL and dedicated key")
        return cls(httpx.AsyncClient(base_url=settings.rag_storage_base_url, timeout=15,
                                     follow_redirects=False, trust_env=False), secret.get_secret_value())

    def for_chat(self, grant: str, request_id: str, *, public_only: bool = False):
        return RagStorageClient(self._http, self._key, search_headers={
            "X-Document-Grant": grant, "X-Request-ID": request_id,
        }, public_only=public_only)

    async def aclose(self):
        await self._http.aclose()

    async def index(self, document: Document, entries: Sequence[tuple[Chunk, Embedding]], *,
                    owner_id: int | None, storage_authorized: bool = False) -> IndexReceipt:
        if not storage_authorized or not 1 <= len(entries) <= 32:
            raise ValueError("Indexing requires authorization and a batch of 1–32 chunks")
        if document.learn is None and owner_id is None:
            origin = document.origin
            if (origin.source_id != "sec-edgar" or origin.format != "html" or not origin.ticker
                    or not origin.cik or not origin.accession or not origin.filing_form
                    or not origin.publication_date or not document.canonical_url):
                raise ValueError("Public external documents must be authorized SEC HTML filings")
        elif document.learn is None and (type(owner_id) is not int or owner_id <= 0):
            raise ValueError("External documents require a private owner")
        if document.learn is not None and document.learn.fixture:
            raise ValueError("Synthetic lessons are not eligible")
        identity = entries[0][1].identity
        if identity.dimensions != 1024 or not identity.model_revision or not identity.model_revision.strip():
            raise ValueError("A 1024-dimensional embedding with an immutable model revision is required")
        chunks = []
        for chunk, embedded in entries:
            if (embedded.chunk_id != chunk.id or embedded.identity != identity or len(embedded.vector) != 1024
                    or chunk.document_id != document.id or chunk.document_version != document.version):
                raise ValueError("Chunk and embedding identities do not match the batch")
            chunks.append({"chunk": chunk.model_dump(mode="json"), "vector": embedded.vector})
        try:
            request = json.dumps({
                "document": document.model_dump(mode="json"), "owner_id": owner_id, "storage_authorized": True,
                "embedding": asdict(identity), "chunks": chunks,
            }, allow_nan=False, separators=(",", ":"), ensure_ascii=False).encode()
        except (ValueError, UnicodeError, TypeError):
            raise ValueError("Invalid indexing payload") from None
        if len(request) > 512 * 1024:
            raise ValueError("Indexing payload exceeds the request limit; use a smaller batch")
        try:
            response = await self._http.post("/internal/ai/rag/index", content=request, headers={
                "Content-Type": "application/json", "X-Rag-Storage-Service-Key": self._key,
            }, follow_redirects=False)
            response.raise_for_status()
            receipt = response.json()
            return IndexReceipt(receipt["documentKey"], receipt["chunksInserted"], receipt["embeddingsInserted"])
        except httpx.HTTPStatusError as exc:
            raise RagStorageError(f"Storage rejected the batch (HTTP {exc.response.status_code})") from None
        except (httpx.HTTPError, ValueError, TypeError, KeyError):
            raise RagStorageError("Storage request failed") from None

    async def activate(self, document: Document, identity: EmbeddingIdentity, *,
                       owner_id: int | None, expected_chunk_count: int) -> None:
        """Publish a version after all batches for the complete document have succeeded."""
        await self._post("activate", {
            "document_id": document.id,
            "document_version": document.version,
            "owner_id": owner_id,
            "expected_chunk_count": expected_chunk_count,
            "embedding": asdict(identity),
        })

    async def search(self, embedding: Embedding, *, query: str | None = None, owner_id: int | None = None,
                     top_k: int | None = None, filters: Mapping[str, str] | None = None) -> list[RetrievalHit]:
        payload = {
            "owner_id": owner_id,
            "embedding": asdict(embedding.identity),
            "vector": embedding.vector,
        }
        if query is not None:
            payload.update(mode="hybrid", query=query)
        if top_k is not None:
            payload["top_k"] = top_k
        if filters is not None:
            payload["filters"] = dict(filters)
        response = await self._post("search", payload)
        try:
            return _HITS.validate_json(response.content)
        except ValueError:
            raise RagStorageError("Invalid retrieval response") from None

    async def visible_passages(self, passages: Sequence[dict[str, str]]) -> set[str]:
        if not self._search_headers or not 1 <= len(passages) <= 24:
            raise ValueError("A scoped grant and bounded passage list are required")
        response = await self._post("visible-passages", {"passages": list(passages)})
        try:
            values = response.json()
            asked = {candidate["chunk_id"] for candidate in passages}
            if not isinstance(values, list) or not all(isinstance(item, str) and item in asked for item in values):
                raise ValueError
            return set(values)
        except (KeyError, ValueError):
            raise RagStorageError("Invalid passage authorization response") from None

    async def _post(self, operation: str, payload: dict) -> httpx.Response:
        try:
            route = f"public/{operation}" if self._public_only else operation
            response = await self._http.post(f"/internal/ai/rag/{route}", json=payload, headers={
                "X-Rag-Storage-Service-Key": self._key,
                **(self._search_headers if operation in {"search", "visible-passages"} else {}),
            }, follow_redirects=False)
            response.raise_for_status()
            return response
        except httpx.HTTPStatusError as exc:
            raise RagStorageError(f"RAG {operation} failed (HTTP {exc.response.status_code})") from None
        except (httpx.HTTPError, ValueError, TypeError):
            raise RagStorageError(f"RAG {operation} request failed") from None
