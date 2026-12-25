"""Asynchronous embedding generation for queries and ingestion chunks."""

import asyncio
import json
from collections.abc import Sequence
from dataclasses import dataclass
from math import isfinite
from typing import Protocol

import httpx
from langchain_ollama import OllamaEmbeddings
from ollama import ResponseError

from app.core.config import Settings
from app.ingestion.models import Chunk

QUERY_INSTRUCTION = (
    "Given a financial research query, retrieve relevant passages from company filings, "
    "financial reports, and authoritative economic or financial educational documents "
    "that answer the query. Match the company, metric, reporting period, and units when specified."
)
PREPROCESSING_VERSION = "sapios-financial-retrieval-v1"


class EmbeddingError(Exception):
    """Embedding failure with a stable public category."""


class EmbeddingInputError(EmbeddingError):
    """Input is empty, invalid or exceeds an input limit."""


class EmbeddingTimeoutError(EmbeddingError):
    """A provider batch exceeded its deadline."""


class EmbeddingProviderError(EmbeddingError):
    """The provider was unavailable or returned invalid embeddings."""


class EmbeddingProvider(Protocol):
    async def aembed_documents(self, texts: list[str]) -> list[list[float]]: ...


@dataclass(frozen=True)
class EmbeddingIdentity:
    provider: str
    model: str
    dimensions: int
    preprocessing_version: str
    model_revision: str | None = None


@dataclass(frozen=True)
class Embedding:
    vector: tuple[float, ...]
    identity: EmbeddingIdentity
    chunk_id: str | None = None


class _StrictEmbedTransport(httpx.AsyncBaseTransport):
    """Set Ollama's truncation flag, which LangChain's public adapter omits."""

    def __init__(self, transport: httpx.AsyncBaseTransport):
        self._transport = transport

    async def handle_async_request(self, request: httpx.Request) -> httpx.Response:
        if request.method == "POST" and request.url.path.endswith("/api/embed"):
            payload = json.loads(await request.aread())
            payload["truncate"] = False
            headers = request.headers.copy()
            headers.pop("content-length", None)
            request = httpx.Request(
                request.method, request.url, json=payload, headers=headers, extensions=request.extensions,
            )
        return await self._transport.handle_async_request(request)

    async def aclose(self) -> None:
        await self._transport.aclose()


class EmbeddingService:
    def __init__(self, provider: EmbeddingProvider, identity: EmbeddingIdentity, settings: Settings):
        self._provider = provider
        self.identity = identity
        self._batch_size = settings.embedding_batch_size
        self._timeout_seconds = settings.embedding_timeout_seconds
        self._max_input_bytes = settings.embedding_max_input_bytes

    @classmethod
    def from_ollama(cls, settings: Settings, *, transport: httpx.AsyncBaseTransport | None = None):
        provider = OllamaEmbeddings(
            model=settings.embedding_model,
            base_url=settings.embedding_base_url or settings.ollama_base_url,
            dimensions=settings.embedding_dimensions,
            num_ctx=settings.embedding_max_input_tokens,
            async_client_kwargs={
                "transport": _StrictEmbedTransport(transport or httpx.AsyncHTTPTransport()),
                "timeout": settings.embedding_timeout_seconds,
                "follow_redirects": False,
            },
        )
        identity = EmbeddingIdentity(
            "ollama", settings.embedding_model, settings.embedding_dimensions,
            PREPROCESSING_VERSION, settings.embedding_model_revision,
        )
        return cls(provider, identity, settings)

    @classmethod
    def from_deepinfra(cls, settings: Settings, *, transport: httpx.AsyncBaseTransport | None = None):
        from app.services.deepinfra_embeddings import DeepInfraEmbeddings

        identity = EmbeddingIdentity(
            "deepinfra", settings.deepinfra_embedding_model, settings.embedding_dimensions,
            PREPROCESSING_VERSION, settings.embedding_model_revision or settings.deepinfra_embedding_revision,
        )
        return cls(DeepInfraEmbeddings(settings, transport=transport), identity, settings)

    async def aclose(self) -> None:
        closer = getattr(self._provider, "aclose", None)
        if closer is not None:
            await closer()

    @classmethod
    def from_settings(cls, settings: Settings, *, transport: httpx.AsyncBaseTransport | None = None):
        if settings.embedding_provider == "deepinfra":
            return cls.from_deepinfra(settings, transport=transport)
        return cls.from_ollama(settings, transport=transport)

    async def embed_query(self, query: str) -> Embedding:
        self._validate_text(query)
        formatted = f"Instruct: {QUERY_INSTRUCTION}\nQuery: {query.strip()}"
        self._validate_text(formatted)
        return Embedding((await self._embed([formatted]))[0], self.identity)

    async def embed_documents(self, documents: Sequence[str | Chunk]) -> list[Embedding]:
        if isinstance(documents, str):
            raise EmbeddingInputError("Expected a sequence of documents")
        documents = tuple(documents)
        texts = [doc.text if isinstance(doc, Chunk) else doc for doc in documents]
        for text in texts:
            self._validate_text(text)
        result = []
        for start in range(0, len(texts), self._batch_size):
            vectors = await self._embed(texts[start:start + self._batch_size])
            for index, vector in enumerate(vectors, start=start):
                doc = documents[index]
                result.append(Embedding(vector, self.identity, doc.id if isinstance(doc, Chunk) else None))
        return result

    def _validate_text(self, text: str) -> None:
        if not isinstance(text, str) or not text.strip() or "\x00" in text:
            raise EmbeddingInputError("Expected nonblank embedding input")
        try:
            if len(text.encode("utf-8")) > self._max_input_bytes:
                raise EmbeddingInputError("Embedding input exceeds the byte limit")
        except UnicodeEncodeError:
            raise EmbeddingInputError("Embedding input is not valid UTF-8") from None

    async def _embed(self, texts: list[str]) -> list[tuple[float, ...]]:
        try:
            async with asyncio.timeout(self._timeout_seconds):
                vectors = await self._provider.aembed_documents(texts)
        except (TimeoutError, httpx.TimeoutException):
            raise EmbeddingTimeoutError("Embedding provider timed out") from None
        except ResponseError as exc:
            detail = exc.error.casefold()
            if exc.status_code == 400 and "context length" in detail and ("exceed" in detail or "too long" in detail):
                raise EmbeddingInputError("Embedding input exceeds the model context") from None
            raise EmbeddingProviderError("Embedding provider rejected the request") from None
        except (httpx.HTTPError, ConnectionError, ValueError, TypeError, KeyError, OverflowError):
            raise EmbeddingProviderError("Embedding provider failed") from None

        if not isinstance(vectors, list) or len(vectors) != len(texts):
            raise EmbeddingProviderError("Unexpected embedding batch size")
        result = []
        for vector in vectors:
            if not isinstance(vector, list) or len(vector) != self.identity.dimensions:
                raise EmbeddingProviderError("Unexpected embedding dimensions")
            try:
                valid = all(type(value) in (float, int) and isfinite(value) for value in vector)
            except OverflowError:
                valid = False
            if not valid or not any(vector):
                raise EmbeddingProviderError("Embedding contains a nonfinite or invalid coordinate")
            result.append(tuple(float(value) for value in vector))
        return result
