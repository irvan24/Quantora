"""DeepInfra embeddings for the existing retrieval identity and batch contract."""

from math import isfinite, sqrt

import httpx

from app.core.config import Settings
from app.services.embedding_service import EmbeddingProviderError

OPENAI_EMBEDDINGS_URL = "https://api.deepinfra.com/v1/openai/embeddings"


class DeepInfraEmbeddings:
    def __init__(self, settings: Settings, *, transport: httpx.AsyncBaseTransport | None = None):
        key = settings.deepinfra_api_key
        if key is None or not key.get_secret_value().strip():
            raise ValueError("DEEPINFRA_API_KEY is required for DeepInfra embeddings")
        self._model = settings.deepinfra_embedding_model
        self._dimensions = settings.embedding_dimensions
        self._client = httpx.AsyncClient(
            headers={"Authorization": f"Bearer {key.get_secret_value()}", "Content-Type": "application/json"},
            timeout=httpx.Timeout(settings.embedding_timeout_seconds, connect=min(5, settings.embedding_timeout_seconds)),
            transport=transport or httpx.AsyncHTTPTransport(retries=1, trust_env=False),
            follow_redirects=False, trust_env=False,
        )

    async def aembed_documents(self, texts: list[str]) -> list[list[float]]:
        try:
            response = await self._client.post(OPENAI_EMBEDDINGS_URL, json={
                "model": self._model,
                "input": texts,
                "encoding_format": "float",
                "dimensions": self._dimensions,
            })
        except httpx.TimeoutException:
            raise
        except httpx.HTTPError:
            raise EmbeddingProviderError("Embedding provider failed") from None
        if response.status_code == 400:
            raise EmbeddingProviderError("Embedding provider rejected the request")
        if response.status_code != 200:
            raise EmbeddingProviderError("Embedding provider failed")
        try:
            payload = response.json()
            rows = payload["data"]
            if not isinstance(rows, list) or len(rows) != len(texts):
                raise EmbeddingProviderError("Unexpected embedding batch size")
            ordered = [None] * len(texts)
            for row in rows:
                index = row["index"]
                vector = row["embedding"]
                if type(index) is not int or not 0 <= index < len(texts) or ordered[index] is not None:
                    raise EmbeddingProviderError("Unexpected embedding batch size")
                ordered[index] = _normalize(vector, self._dimensions)
            if any(item is None for item in ordered):
                raise EmbeddingProviderError("Unexpected embedding batch size")
            return ordered
        except EmbeddingProviderError:
            raise
        except (ValueError, TypeError, KeyError):
            raise EmbeddingProviderError("Embedding provider failed") from None

    async def aclose(self) -> None:
        await self._client.aclose()


def _normalize(vector, dimensions: int) -> list[float]:
    if not isinstance(vector, list) or len(vector) != dimensions:
        raise EmbeddingProviderError("Unexpected embedding dimensions")
    try:
        values = [float(value) for value in vector]
    except (TypeError, ValueError, OverflowError):
        raise EmbeddingProviderError("Embedding contains a nonfinite or invalid coordinate") from None
    if not all(isfinite(value) for value in values) or not any(values):
        raise EmbeddingProviderError("Embedding contains a nonfinite or invalid coordinate")
    norm = sqrt(sum(value * value for value in values))
    if not isfinite(norm) or norm <= 0:
        raise EmbeddingProviderError("Embedding contains a nonfinite or invalid coordinate")
    return [value / norm for value in values]
