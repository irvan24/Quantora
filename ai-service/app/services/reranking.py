"""Optional reranking of the existing hybrid candidate set."""

import asyncio
from collections.abc import Mapping, Sequence
from dataclasses import dataclass
import logging
from math import isfinite
from threading import Lock
from typing import Protocol

import httpx

from app.core.config import Settings
from app.services.embedding_service import QUERY_INSTRUCTION
from app.services.retrieval import RetrievalHit, Retriever

logger = logging.getLogger(__name__)
CANDIDATE_K = 12
RESULT_K = 5
MAX_LENGTH = 1024


class Reranker(Protocol):
    async def score(self, query: str, passages: Sequence[str]) -> Sequence[float]:
        """Return one relevance score per passage, in input order."""


class RerankerBusyError(Exception):
    """The inference concurrency limit has been reached."""


class QwenReranker:
    def __init__(self, settings: Settings):
        self._model_path = settings.reranker_model_path
        self._device = settings.reranker_device
        self._batch_size = settings.reranker_batch_size
        self._timeout_seconds = settings.reranker_timeout_seconds
        self._slots = asyncio.Semaphore(settings.reranker_max_concurrency)
        self._load_lock = Lock()
        self._model = None

    async def score(self, query: str, passages: Sequence[str]) -> Sequence[float]:
        if not passages:
            return []
        if self._slots.locked():
            raise RerankerBusyError()
        await self._slots.acquire()
        worker = asyncio.create_task(asyncio.to_thread(self._predict, query, tuple(passages)))

        def release(completed: asyncio.Task) -> None:
            self._slots.release()
            if not completed.cancelled():
                completed.exception()  # A timed-out caller no longer awaits the result.

        worker.add_done_callback(release)
        # Native inference cannot be interrupted. Keep the slot until the worker
        # actually exits, even when the caller has timed out or disconnected.
        async with asyncio.timeout(self._timeout_seconds):
            return await asyncio.shield(worker)

    def _predict(self, query: str, passages: tuple[str, ...]) -> list[float]:
        import torch
        from sentence_transformers import CrossEncoder

        with self._load_lock:
            if self._model is None:
                self._model = CrossEncoder(
                    self._model_path, local_files_only=True, trust_remote_code=False, max_length=MAX_LENGTH,
                    device=self._device, model_kwargs={"dtype": torch.float32} if self._device == "cpu" else {},
                )
        # The official checkpoint supplies its query/document chat template and
        # LogitScore module. Sigmoid turns yes-minus-no log odds into P(yes).
        scores = self._model.predict(
            [(query, passage) for passage in passages], batch_size=self._batch_size,
            activation_fn=torch.nn.Sigmoid(), show_progress_bar=False,
        )
        return scores.tolist()

    async def warmup(self) -> None:
        await asyncio.to_thread(self._predict, "warmup", ("warmup passage",))


class DeepInfraReranker:
    """Hosted Qwen3 reranker. Scores stay in document order and in [0, 1]."""

    def __init__(self, settings: Settings, *, transport: httpx.AsyncBaseTransport | None = None):
        key = settings.deepinfra_api_key
        if key is None or not key.get_secret_value().strip():
            raise ValueError("DEEPINFRA_API_KEY is required for DeepInfra reranking")
        self._model = settings.deepinfra_reranker_model
        self._timeout_seconds = settings.reranker_timeout_seconds
        self._slots = asyncio.Semaphore(settings.reranker_max_concurrency)
        self._instruction = QUERY_INSTRUCTION
        self._client = httpx.AsyncClient(
            headers={"Authorization": f"Bearer {key.get_secret_value()}", "Content-Type": "application/json"},
            timeout=httpx.Timeout(settings.reranker_timeout_seconds, connect=min(5, settings.reranker_timeout_seconds)),
            transport=transport or httpx.AsyncHTTPTransport(retries=1, trust_env=False),
            follow_redirects=False, trust_env=False,
        )

    async def score(self, query: str, passages: Sequence[str]) -> Sequence[float]:
        if not passages:
            return []
        if self._slots.locked():
            raise RerankerBusyError()
        await self._slots.acquire()
        try:
            try:
                async with asyncio.timeout(self._timeout_seconds):
                    response = await self._client.post(
                        f"https://api.deepinfra.com/v1/inference/{self._model}",
                        json={"queries": [query], "documents": list(passages), "instruction": self._instruction},
                    )
            except (TimeoutError, httpx.TimeoutException):
                raise TimeoutError from None
            except httpx.HTTPError:
                raise RuntimeError("Reranker provider failed") from None
            if response.status_code != 200:
                raise RuntimeError("Reranker provider failed")
            try:
                scores = response.json()["scores"]
            except (ValueError, TypeError, KeyError):
                raise RuntimeError("Reranker provider failed") from None
            if (not isinstance(scores, list) or len(scores) != len(passages)
                    or not all(type(score) in (int, float) and isfinite(score) and 0 <= score <= 1 for score in scores)):
                raise ValueError("Invalid reranker scores")
            return [float(score) for score in scores]
        finally:
            self._slots.release()

    async def warmup(self) -> None:
        return None

    async def aclose(self) -> None:
        await self._client.aclose()


def create_reranker(settings: Settings):
    if not settings.sapio_document_reranking_enabled:
        return None
    if settings.reranker_provider == "deepinfra":
        return DeepInfraReranker(settings)
    return QwenReranker(settings)


@dataclass(frozen=True)
class RerankRun:
    candidates: tuple[RetrievalHit, ...]
    ranked: tuple[RetrievalHit, ...]
    fallback_reason: str | None = None


class RerankedRetriever:
    def __init__(self, hybrid: Retriever, reranker: Reranker):
        self._hybrid = hybrid
        self._reranker = reranker

    async def retrieve(self, query: str, *, owner_id: int | None = None,
                       top_k: int | None = None, filters: Mapping[str, str] | None = None
                       ) -> Sequence[RetrievalHit]:
        if top_k is not None and top_k < 1:
            raise ValueError("top_k must be positive")
        run = await self.rank_candidates(query, owner_id=owner_id, filters=filters)
        return run.ranked[:min(top_k, RESULT_K) if top_k is not None else RESULT_K]

    async def rank_candidates(self, query: str, *, owner_id: int | None = None,
                              filters: Mapping[str, str] | None = None) -> RerankRun:
        candidates = tuple(await self._hybrid.retrieve(query, owner_id=owner_id,
                                                       top_k=CANDIDATE_K, filters=filters))[:CANDIDATE_K]
        if not candidates:
            return RerankRun(candidates, candidates)
        try:
            scores = await self._reranker.score(query, [hit.content for hit in candidates])
            if len(scores) != len(candidates) or not all(isfinite(score) for score in scores):
                raise ValueError("Invalid reranker scores")
            # Stable ties preserve the original hybrid order.
            order = sorted(range(len(candidates)), key=scores.__getitem__, reverse=True)
            return RerankRun(candidates, tuple(candidates[i] for i in order))
        except TimeoutError:
            reason = "timeout"
        except RerankerBusyError:
            reason = "busy"
        except Exception:
            reason = "error"
        logger.warning("Reranking fell back to hybrid order (%s)", reason)
        return RerankRun(candidates, candidates, reason)
