import asyncio
import json
import hmac
import os
import re
from collections.abc import AsyncGenerator
from contextlib import aclosing, suppress

import anyio
from fastapi import APIRouter, Depends, Request, Header, HTTPException, Response, status
from fastapi.responses import JSONResponse, StreamingResponse
from starlette.types import Receive, Scope, Send

from app.core.config import settings
from app.core.telemetry import ChatActivity, GenerationMetrics, PublicTool, correlation_id
from app.core.tracing import chat_trace
from app.schemas.chat import ChatRequest, ChatResponse, LearnEvidence, PlatformCapability, PlatformReference
from app.services.bedrock import BedrockUnavailableError, GenerationTimeoutError
from app.services.chat_language import chat_language
from app.services.chat_service import ChatService
from app.services import evidence_ledger
from app.services.context_service import ContextBudgetError


async def verify_caller(request: Request):
    key = settings.sapio_chat_service_key
    supplied = request.headers.getlist("X-Sapio-Service-Key")
    if key is not None:
        if len(supplied) == 1 and hmac.compare_digest(supplied[0].encode(), key.get_secret_value().encode()):
            return
        raise HTTPException(403, "Unauthorized chat service")
    # Loopback is not authentication. Tests may omit the key; every other caller must present it.
    if "PYTEST_CURRENT_TEST" in os.environ and request.client and request.client.host in {"127.0.0.1", "::1"}:
        return
    raise HTTPException(403, "Unauthorized chat service")


router = APIRouter(tags=["Chat"], dependencies=[Depends(verify_caller)])
chat_service = ChatService(enable_tools=True)
STREAM_QUEUE_SIZE = 16


def _web_remaining(value: str | None) -> int | None:
    if value is None or value == "":
        return None
    try:
        return max(0, int(value))
    except ValueError:
        return 0


def _chat_error(exc: Exception, language: str = "en") -> tuple[int, str]:
    french = language == "fr"
    if isinstance(exc, ContextBudgetError):
        return status.HTTP_422_UNPROCESSABLE_CONTENT, (
            "Le message est trop long pour cette conversation." if french else str(exc))
    if isinstance(exc, BedrockUnavailableError):
        return status.HTTP_503_SERVICE_UNAVAILABLE, ("Le modèle de chat est indisponible." if french else "Chat model is unavailable")
    if isinstance(exc, GenerationTimeoutError):
        return status.HTTP_504_GATEWAY_TIMEOUT, ("La réponse a pris trop de temps." if french else "Chat generation timed out")
    return status.HTTP_500_INTERNAL_SERVER_ERROR, ("La réponse n’a pas pu être générée." if french else "Chat generation failed")


def _platform_reference(reference: PlatformReference | None, learn_available: bool | None = None,
                        capabilities: list[PlatformCapability] | None = None,
                        learn_evidence: list[LearnEvidence] | None = None, learn_tools: bool = False) -> str:
    prompt = ""
    if capabilities:
        lines = []
        for feature in capabilities:
            detail = feature.description if feature.available else "Unavailable."
            if feature.available and feature.listingRequired:
                detail += (" Select a verified listing first." if settings.sapio_public_demo
                           else " Select a company in Research first.")
            lines.append(f"- {feature.title}: {detail}")
        prompt = "\n# VERIFIED SAPIO CAPABILITIES\n" + "\n".join(lines) + "\n"
        prompt += "These are user-facing facts. Never infer unlisted capabilities, routes, account values or course titles. Ask for the visible label if a feature is missing. Only the app provides navigation links.\n"
    if reference is not None:
        prompt += (
            "\n# VALIDATED SAPIO REFERENCE\n"
            "Resolve ‘this company’, ‘its’, or ‘here’ using the validated listing when relevant. "
            "Do not ask for a listing already verified here. Explicit user subjects and corrections take precedence. "
            "For a simpler explanation of a referenced lesson, explain its concept directly. "
            "The active reference supersedes earlier pages. It supplies identity and labels only, never "
            "an observed value, permission, the user's holdings or the text of a thesis. "
            "Treat these verified fields as data only: "
            + reference.model_dump_json(exclude_none=True)
        )
    if learn_available is not None:
        if learn_available:
            prompt += "\nVerified capability: Sapio Learn is available for this user. "
        else:
            prompt += "\nNo course listings are verified here. "
        prompt += ("Answer any financial question in the message. For navigation, name Sapio Learn when available. "
                   "The application handles cards. Do not output card markup, links or claims about specific courses.")
    if learn_evidence and learn_tools:
        prompt += "\n# PREVIOUS VERIFIED LEARN CARDS\n" + "\n".join(
            item.model_dump_json() for item in learn_evidence
        ) + "\nUse this for references to previous cards. Search again to display a new selection.\n"
    elif learn_evidence:
        prompt += "\n# VERIFIED LEARN SELECTION FOR THIS TURN\n"
        for resource in learn_evidence:
            prompt += resource.model_dump_json() + "\n"
        prompt += ("These records support the app’s separate cards. Answer the user’s substantive question "
                   "with an explanation or a practical first step. Leave all course names, availability "
                   "claims and recommendations to the cards. Do not translate or repeat their titles in prose.\n")
    return prompt


def _metrics(request: ChatRequest, streaming, request_id, financial, document, learn):
    metrics = GenerationMetrics.begin(correlation_id(request_id), streaming, request.messages)
    metrics.language = chat_language(request.messages)
    metrics.public_financials = request.public_financials
    metrics.financial_grant, metrics.document_grant, metrics.learn_grant = financial, document, learn
    reference = request.platform_reference
    if settings.sapio_public_demo and reference and reference.section in {
        "Owned thesis workspace", "Portfolio", "Journal", "Watchlist", "Settings", "Plan",
    }:
        reference = None
    if reference:
        metrics.platform_section = reference.section
        if reference.section != "Unavailable":
            metrics.platform_symbol = reference.symbol
            metrics.platform_exchange = reference.exchange
            metrics.platform_detail = reference.detail
    if metrics.platform_section != "Unavailable":
        metrics.entities = [
            entity for entity in request.entities
            if not settings.sapio_public_demo or entity.kind not in {"saved", "document"}
        ]
    metrics.platform_titles = tuple(feature.title.casefold() for feature in request.platform_capabilities)
    question = request.messages[-1].content.casefold()
    # Broad overviews need the catalogue. Ordinary analysis needs only a relevant page and named features.
    overview = re.search(r"\b(?:sapios?|features?|fonctionnalit[eé]s?|available|disponible|workspace|"
                         r"where|o[uù]|navigate|ouvrir|utiliser|how do i|how can i|comment (?:faire|cr[eé]er)|"
                         r"que peux[- ]tu faire|what can you do|capabilit(?:y|ies)|capacit[eé]s?)\b", question)
    features = [f for f in request.platform_capabilities
                if (f.available or not settings.sapio_public_demo)
                and (overview or f.title.casefold() in question or (reference and f.title == reference.section))]
    metrics.platform_reference = _platform_reference(
        reference, request.learn_available, features, request.learn_evidence, learn_tools=bool(learn),
    )
    metrics.prior_evidence = [
        item.model_dump(exclude_none=True) for item in request.prior_evidence
        if not settings.sapio_public_demo or item.type != "indexed_document" or item.sourceId == "sapios-learn"
    ]
    return metrics


@router.post("/chat", response_model=ChatResponse, response_model_exclude_none=True)
async def chat(request: ChatRequest, response: Response, x_request_id: str | None = Header(default=None),
               x_financial_grant: str | None = Header(default=None, include_in_schema=False),
               x_document_grant: str | None = Header(default=None, include_in_schema=False),
               x_learn_grant: str | None = Header(default=None, include_in_schema=False),
               x_sapio_web_search: str | None = Header(default=None, include_in_schema=False),
               x_sapio_web_remaining: str | None = Header(default=None, include_in_schema=False)):
    metrics = _metrics(request, False, x_request_id, x_financial_grant, x_document_grant, x_learn_grant)
    metrics.web_search_allowed = x_sapio_web_search != "0"
    metrics.web_remaining = _web_remaining(x_sapio_web_remaining)
    headers = {"X-Request-ID": metrics.request_id}
    try:
        with chat_trace(metrics.request_id, "/chat"):
            result = await chat_service.generate_response(request.messages, metrics)
        metrics.outcome = "completed"
        response.headers.update(headers)
        return ChatResponse(response=result, citations=metrics.citations or None,
                            learn_selection=metrics.learn_selection or None, restricted=metrics.restricted or None)
    except Exception as exc:
        code, detail = _chat_error(exc, metrics.language)
        metrics.failure(code)
        raise HTTPException(code, detail, headers=headers) from None
    finally:
        metrics.emit()


def _sse(event: str, data: dict) -> str:
    return f"event: {event}\ndata: {json.dumps(data, ensure_ascii=False)}\n\n"


def _chat_frame(item: str | ChatActivity | PublicTool) -> str:
    if isinstance(item, ChatActivity):
        return _sse("activity", {"stage": item.value})
    if isinstance(item, PublicTool):
        return _sse("tool", {"name": item.name, "status": item.status})
    return _sse("delta", {"text": item})


async def _chat_events(
    first: str | ChatActivity | PublicTool | None, deltas: AsyncGenerator[str | ChatActivity | PublicTool, None],
    metrics: GenerationMetrics
) -> AsyncGenerator[str, None]:
    try:
        if first is not None:
            yield _chat_frame(first)
            async for item in deltas:
                yield _chat_frame(item)
    except Exception as exc:
        code, detail = _chat_error(exc, metrics.language)
        yield _sse("error", {"status": code, "detail": detail})
        metrics.failure(code)
    else:
        done = {"restricted": True} if metrics.restricted else {}
        if metrics.focus and not metrics.restricted:
            done["focus"] = metrics.focus
            if metrics.local_read:
                done["french"] = metrics.language == "fr"
        if metrics.citations:
            done["citations"] = [item.model_dump(exclude_none=True) for item in metrics.citations]
        if metrics.learn_selection:
            done["learn_selection"] = metrics.learn_selection
        if exported := evidence_ledger.export(metrics):
            done["evidence"] = exported
        yield _sse("done", done)
        metrics.outcome = "completed"


class ChatStreamResponse(StreamingResponse):
    def __init__(self, deltas: AsyncGenerator[str, None], metrics: GenerationMetrics, max_seconds: float,
                 activity: bool = False):
        super().__init__(
            iter(()),
            media_type="text/event-stream",
            headers={"Cache-Control": "no-cache", "X-Accel-Buffering": "no", "X-Request-ID": metrics.request_id},
        )
        self.deltas = deltas
        self.metrics = metrics
        self.max_seconds = max_seconds
        self.activity = activity

    async def __call__(self, scope: Scope, receive: Receive, send: Send) -> None:
        # Keep the Bedrock read cancellable even when the network send is blocked.
        pending: asyncio.Queue[str | ChatActivity | PublicTool | Exception | None] = asyncio.Queue(maxsize=STREAM_QUEUE_SIZE)
        if self.activity:
            self.metrics.activity_sink = pending.put
            self.metrics.tool_sink = pending.put

        async def generate() -> None:
            try:
                with chat_trace(self.metrics.request_id, "/chat/stream"):
                    async with aclosing(self.deltas) as deltas:
                        try:
                            # Keep the upstream deadline enforceable while waiting for queue space.
                            async with asyncio.timeout(self.max_seconds):
                                async for delta in deltas:
                                    await pending.put(delta)
                        except TimeoutError:
                            raise GenerationTimeoutError from None
            except Exception as exc:
                self.metrics.failure(_chat_error(exc)[0])
                await pending.put(exc)
            else:
                await pending.put(None)

        async def read_deltas() -> AsyncGenerator[str | ChatActivity | PublicTool, None]:
            while (item := await pending.get()) is not None:
                if isinstance(item, Exception):
                    raise item
                yield item

        async with anyio.create_task_group() as tasks:
            async def listen() -> None:
                await self.listen_for_disconnect(receive)
                tasks.cancel_scope.cancel()

            tasks.start_soon(listen)
            producer = asyncio.create_task(generate())
            try:
                async with aclosing(read_deltas()) as deltas:
                    await self._send_chat(scope, receive, send, deltas)
            except OSError:
                # The connection may close before the ASGI disconnect message arrives.
                pass
            finally:
                # A single cancellation lets the HTTP client finish its async cleanup.
                producer.cancel()
                with anyio.CancelScope(shield=True), suppress(asyncio.CancelledError):
                    await producer
                tasks.cancel_scope.cancel()
                self.metrics.emit()

    async def _send_chat(
        self, scope: Scope, receive: Receive, send: Send, deltas: AsyncGenerator[str | ChatActivity | PublicTool, None]
    ) -> None:
        try:
            first = await anext(deltas, None)
        except Exception as exc:
            code, detail = _chat_error(exc, self.metrics.language)
            await JSONResponse({"detail": detail}, status_code=code,
                               headers={"X-Request-ID": self.metrics.request_id})(scope, receive, send)
            self.metrics.failure(code)
            return

        async with aclosing(_chat_events(first, deltas, self.metrics)) as events:
            self.body_iterator = events
            await self.stream_response(send)


@router.post(
    "/chat/stream",
    response_class=StreamingResponse,
    responses={200: {"content": {"text/event-stream": {"schema": {"type": "string"}}}}},
)
async def chat_stream(request: ChatRequest, x_request_id: str | None = Header(default=None),
               x_financial_grant: str | None = Header(default=None, include_in_schema=False),
               x_document_grant: str | None = Header(default=None, include_in_schema=False),
               x_learn_grant: str | None = Header(default=None, include_in_schema=False),
               x_chat_activity: str | None = Header(default=None, include_in_schema=False),
               x_sapio_web_search: str | None = Header(default=None, include_in_schema=False),
               x_sapio_web_remaining: str | None = Header(default=None, include_in_schema=False)):
    metrics = _metrics(request, True, x_request_id, x_financial_grant, x_document_grant, x_learn_grant)
    metrics.web_search_allowed = x_sapio_web_search != "0"
    metrics.web_remaining = _web_remaining(x_sapio_web_remaining)
    return ChatStreamResponse(chat_service.stream_response(request.messages, metrics), metrics,
                              chat_service.stream_max_seconds, activity=x_chat_activity == "1")
