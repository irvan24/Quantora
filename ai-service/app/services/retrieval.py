"""Provider-independent contract for retrieving source passages."""

from collections.abc import Mapping, Sequence
from typing import Protocol

from pydantic import BaseModel, ConfigDict, Field

from app.services.embedding_service import Embedding


class Provenance(BaseModel):
    model_config = ConfigDict(frozen=True)

    document_id: str = Field(alias="documentId")
    document_version: str = Field(alias="documentVersion")
    source_id: str = Field(alias="sourceId")
    chunk_index: int = Field(alias="chunkIndex")
    document: dict
    chunk: dict


class RetrievalHit(BaseModel):
    model_config = ConfigDict(frozen=True)

    chunk_id: str = Field(alias="chunkId")
    content: str
    distance: float
    similarity: float
    provenance: Provenance
    rrf_score: float | None = Field(default=None, alias="rrfScore")


class Retriever(Protocol):
    async def retrieve(self, query: str, *, owner_id: int | None = None,
                       top_k: int | None = None, filters: Mapping[str, str] | None = None
                       ) -> Sequence[RetrievalHit]:
        """Retrieve passages using an owner ID obtained from authenticated backend context."""


class QueryEmbedder(Protocol):
    async def embed_query(self, query: str) -> Embedding: ...


class VectorSearch(Protocol):
    async def search(self, embedding: Embedding, *, owner_id: int | None,
                     top_k: int | None, filters: Mapping[str, str] | None) -> Sequence[RetrievalHit]: ...


class SemanticRetriever:
    def __init__(self, embedder: QueryEmbedder, search: VectorSearch):
        self._embedder = embedder
        self._search = search

    async def retrieve(self, query: str, *, owner_id: int | None = None,
                       top_k: int | None = None, filters: Mapping[str, str] | None = None
                       ) -> Sequence[RetrievalHit]:
        embedding = await self._embedder.embed_query(query)
        return await self._search.search(embedding, owner_id=owner_id, top_k=top_k, filters=filters)


class HybridSearch(Protocol):
    async def search(self, embedding: Embedding, *, query: str, owner_id: int | None,
                     top_k: int | None, filters: Mapping[str, str] | None) -> Sequence[RetrievalHit]: ...


class HybridRetriever:
    def __init__(self, embedder: QueryEmbedder, search: HybridSearch):
        self._embedder = embedder
        self._search = search

    async def retrieve(self, query: str, *, owner_id: int | None = None,
                       top_k: int | None = None, filters: Mapping[str, str] | None = None
                       ) -> Sequence[RetrievalHit]:
        embedding = await self._embedder.embed_query(query)
        return await self._search.search(embedding, query=query, owner_id=owner_id,
                                         top_k=top_k, filters=filters)
