"""Write an explicit batch of ingested chunks and embeddings to private Spring storage."""

from collections.abc import Sequence
from dataclasses import asdict, dataclass
import json

import httpx

from app.core.config import Settings
from app.ingestion.models import Chunk, Document
from app.services.embedding_service import Embedding



class RagStorageError(Exception):
    """Storage failed without exposing document data or the credential."""


@dataclass(frozen=True)
class IndexReceipt:
    document_key: str
    chunks_inserted: int
    embeddings_inserted: int


class RagStorageClient:
    def __init__(self, http: httpx.AsyncClient, service_key: str):
        if len(service_key.encode()) < 32:
            raise ValueError("A dedicated RAG storage key is required")
        self._http = http
        self._key = service_key

    @classmethod
    def from_settings(cls, settings: Settings):
        secret = settings.sapio_rag_storage_service_key
        if not settings.rag_storage_base_url or not secret or len(secret.get_secret_value().encode()) < 32:
            raise ValueError("Configure the private RAG storage URL and dedicated key")
        return cls(httpx.AsyncClient(base_url=settings.rag_storage_base_url, timeout=15,
                                     follow_redirects=False, trust_env=False), secret.get_secret_value())

    async def aclose(self):
        await self._http.aclose()

    async def index(self, document: Document, entries: Sequence[tuple[Chunk, Embedding]], *,
                    owner_id: int | None, storage_authorized: bool = False) -> IndexReceipt:
        if not storage_authorized or not 1 <= len(entries) <= 32:
            raise ValueError("Indexing requires authorization and a batch of 1–32 chunks")
        if document.learn is None and (type(owner_id) is not int or owner_id <= 0):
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
