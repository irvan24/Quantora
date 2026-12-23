"""Private SSE transport for the Spring-owned development workflow."""

import asyncio
import hmac
import json
import logging
from contextlib import aclosing, asynccontextmanager
from datetime import datetime, timedelta, timezone
from time import monotonic
from typing import Annotated
from uuid import UUID

from fastapi import APIRouter, HTTPException, Request
from fastapi.responses import StreamingResponse
from langgraph.checkpoint.postgres.aio import AsyncPostgresSaver
from psycopg_pool import AsyncConnectionPool
from pydantic import AwareDatetime, BaseModel, ConfigDict, StringConstraints, ValidationError

from app.core.tracing import chat_trace
from app.routers.chat import _sse, chat_service

from .budget import Budget
from .config import research_settings as config
from .graph import build_graph
from .research import ResearchRuntime

logger = logging.getLogger(__name__)
router = APIRouter(include_in_schema=False)
MAX_BODY = 18_000


class Execution(BaseModel):
    model_config = ConfigDict(extra="forbid")
    run_id: UUID
    question: Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=4000, pattern=r"^[^\x00]+$")]
    deadline: AwareDatetime


@asynccontextmanager
async def research_lifespan(app):
    if not config.enabled:
        yield
        return
    if not config.service_key or len(config.service_key.get_secret_value().encode()) < 32 or not config.checkpoint_dsn:
        raise RuntimeError("Configure the Deep Research service key and isolated checkpoint DSN")
    async with AsyncConnectionPool(config.checkpoint_dsn.get_secret_value(), open=False, min_size=1,
                                   max_size=config.max_runs + 4, timeout=5,
                                   kwargs={"autocommit": True, "prepare_threshold": 0}) as pool:
        await pool.wait(timeout=5)
        async with pool.connection() as conn:
            cursor = await conn.execute("SELECT current_schema(), to_regclass('sapio_research_budget')")
            schema, ledger = await cursor.fetchone()
            if schema != "sapio_checkpoints" or ledger is None:
                raise RuntimeError("Initialize the isolated sapio_checkpoints schema before enabling Deep Research")
        app.state.research_pool = pool
        app.state.research_graph = build_graph(AsyncPostgresSaver(pool))
        app.state.research_slots = asyncio.Semaphore(config.max_runs)
        yield


def _web_remaining(value: str | None) -> int | None:
    if value is None or value == "":
        return None
    try:
        return max(0, int(value))
    except ValueError:
        return 0


async def frames(app, execution: Execution, request_id: str, document_grant: str | None, financial_grant: str | None,
                 web_allowed: bool = True, web_remaining: int | None = None):
    run_id = str(execution.run_id)
    pool = app.state.research_pool
    graph = app.state.research_graph
    deadline = min(execution.deadline, datetime.now(timezone.utc) + timedelta(seconds=config.max_seconds))
    budget = Budget(pool, run_id, deadline, config.limits)
    ctx = ResearchRuntime(chat_service, budget, request_id, document_grant, financial_grant,
                          web_allowed=web_allowed, web_remaining=web_remaining)
    started = monotonic()
    outcome = "interrupted"
    iteration = 0
    evidence_count = 0
    consumption: dict[str, int] = {}
    try:
        # Keep a session-scoped lock through graph loading, execution and final checkpoint read.
        async with asyncio.timeout_at(asyncio.get_running_loop().time() + max(0, (deadline - datetime.now(timezone.utc)).total_seconds())):
            async with app.state.research_slots, pool.connection() as conn:
                cursor = await conn.execute("SELECT pg_try_advisory_lock(hashtextextended(%s, 73320))", (run_id,))
                if not (await cursor.fetchone())[0]:
                    yield _sse("error", {"status": 409, "detail": "Research already executing"})
                    return
                try:
                    await budget.open()
                    remaining = (budget.deadline - datetime.now(timezone.utc)).total_seconds()
                    request = {"configurable": {"thread_id": run_id}, "recursion_limit": 16,
                               "run_name": "sapio_deep_research", "metadata": {"research_run_id": run_id}}
                    with chat_trace(request_id, "/internal/research/stream"):
                        async with asyncio.timeout(max(0, remaining)):
                            checkpoint = await graph.aget_state(request)
                            initial = {"run_id": run_id, "question": execution.question} if not checkpoint.values else None
                            if initial is None and (checkpoint.values.get("question") != execution.question
                                                    or checkpoint.values.get("run_id") != run_id):
                                yield _sse("error", {"status": 403, "detail": "Research scope does not match"})
                                return
                            if initial is not None or checkpoint.next:
                                async with aclosing(graph.astream(initial, request, context=ctx, stream_mode="custom",
                                                                  durability="sync")) as stream:
                                    async for item in stream:
                                        yield _sse(item["event"], {"runId": run_id, **item})
                                checkpoint = await graph.aget_state(request)
                            final = checkpoint.values
                    outcome = final.get("status", "failed")
                    iteration = final.get("iteration", 0)
                    evidence_count = len(final.get("evidence", {}))
                    report = final.get("report")
                    citations = final.get("citations", [])
                    published_passages = {passage["chunkId"] for item in citations if item.get("type") == "indexed_document"
                                          for passage in item["passages"]}
                    visible = await ctx.check_document_sources(citations, "publication")
                    consumption = await budget.snapshot()
                    if (not published_passages <= visible
                            or any(item.get("type") == "financial_data" for item in citations) and not financial_grant
                            or any(item.get("provider") == "parallel" for item in citations) and not (config.web_enabled and ctx.web_allowed)):
                        outcome, report, citations = "abstained", "The saved research sources are unavailable for this attempt.", []
                    if outcome not in {"completed", "partial", "abstained"} or not report:
                        outcome = "failed"
                        yield _sse("error", {"status": 503, "detail": "Research could not finish"})
                        return
                    yield _sse("delta", {"text": report})
                    yield _sse("research_done", {"version": 1, "status": outcome, "citations": citations})
                finally:
                    try:
                        await conn.execute("SELECT pg_advisory_unlock(hashtextextended(%s, 73320))", (run_id,))
                    except BaseException:
                        # A cancelled connection must not return to the pool with a session lock.
                        await conn.close()
                        raise
    except TimeoutError:
        outcome = "failed"
        yield _sse("error", {"status": 504, "detail": "Research deadline exceeded"})
    except asyncio.CancelledError:
        outcome = "interrupted"
        raise
    except Exception:
        outcome = "failed"
        yield _sse("error", {"status": 503, "detail": "Research could not finish"})
    finally:
        logger.info("%s", json.dumps({"event": "deep_research", "run_id": run_id, "request_id": request_id,
                                      "outcome": outcome, "iterations": iteration, "evidence_count": evidence_count,
                                      "budget": consumption, "duration_ms": round((monotonic() - started) * 1000)}))


@router.post("/internal/research/stream")
async def execute(request: Request):
    if not config.enabled or not config.service_key:
        raise HTTPException(404)
    provided = request.headers.get("X-Deep-Research-Key", "")
    if not hmac.compare_digest(provided.encode(), config.service_key.get_secret_value().encode()):
        raise HTTPException(403)
    body = bytearray()
    async for chunk in request.stream():
        if len(body) + len(chunk) > MAX_BODY:
            raise HTTPException(413)
        body.extend(chunk)
    try:
        execution = Execution.model_validate_json(body)
        request_id = str(UUID(request.headers.get("X-Request-ID", "")))
    except (ValidationError, ValueError):
        raise HTTPException(422, "Invalid research attempt") from None
    return StreamingResponse(
        frames(request.app, execution, request_id, request.headers.get("X-Document-Grant"),
               request.headers.get("X-Financial-Grant"), request.headers.get("X-Sapio-Web-Search") != "0",
               _web_remaining(request.headers.get("X-Sapio-Web-Remaining"))),
        media_type="text/event-stream", headers={"Cache-Control": "no-store", "X-Accel-Buffering": "no"},
    )
