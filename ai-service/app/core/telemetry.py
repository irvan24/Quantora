import json
import logging
from collections.abc import Awaitable, Callable
from dataclasses import dataclass, field
from enum import StrEnum
from time import monotonic
from uuid import UUID, uuid4

from app.schemas.chat import ChatMessage
from typing import TYPE_CHECKING

if TYPE_CHECKING:
    from app.services.citations import Citation

logger = logging.getLogger("uvicorn.error.sapio_ai")


def correlation_id(value: str | None) -> str:
    if value and len(value) == 36:
        try:
            return str(UUID(value))
        except ValueError:
            pass
    return str(uuid4())


class ChatActivity(StrEnum):
    DOCUMENTS = "documents"
    WEB = "web"
    FINANCIAL_DATA = "financial_data"
    CALCULATION = "calculation"
    LEARNING_RESOURCES = "learning_resources"
    WRITING = "writing"


@dataclass
class GenerationMetrics:
    request_id: str
    streaming: bool
    input_messages: int
    context_utf16_units: int
    started: float = field(default_factory=monotonic)
    first_text_ms: float | None = None
    outcome: str = "cancelled"
    error_code: str | None = None
    provider_reason: str | None = None
    estimated_prompt_tokens: int | None = None
    selected_messages: int | None = None
    prompt_tokens: int | None = None
    generated_tokens: int | None = None
    tokens_per_second: float | None = None
    token_source: str | None = None

    activity_sink: Callable[[ChatActivity], Awaitable[None]] | None = field(default=None, repr=False)
    language: str = field(default="en", repr=False)
    platform_titles: tuple[str, ...] = field(default=(), repr=False)
    platform_reference: str = field(default="", repr=False)
    platform_symbol: str | None = field(default=None, repr=False)
    evidence_route: str | None = None
    document_grant: str | None = field(default=None, repr=False)
    financial_grant: str | None = field(default=None, repr=False)
    learn_grant: str | None = field(default=None, repr=False)
    learn_selection: list[str] = field(default_factory=list, repr=False)
    financial_sequence: int = 0
    financial_evidence: list[dict] = field(default_factory=list, repr=False)
    citations: list["Citation"] = field(default_factory=list, repr=False)
    citation_stats: dict = field(default_factory=dict)
    tool_events: list[dict] = field(default_factory=list)
    inference_rounds: int = 0
    tool_limit: str | None = None
    prompt_tokens_total: int | None = None
    generated_tokens_total: int | None = None

    @classmethod
    def begin(cls, request_id: str, streaming: bool, messages: list[ChatMessage]):
        size = sum(len(message.content.encode("utf-16-le", errors="surrogatepass")) // 2 for message in messages)
        return cls(request_id, streaming, len(messages), size)

    def first_text(self):
        if self.first_text_ms is None:
            self.first_text_ms = round((monotonic() - self.started) * 1000, 2)

    def provider(self, metadata: dict, usage: dict | None = None):
        reason = metadata.get("stopReason")
        if isinstance(reason, str):
            self.provider_reason = reason
        if usage is None:
            return
        self.token_source = "bedrock"
        for key, name, total in (
            ("input_tokens", "prompt_tokens", "prompt_tokens_total"),
            ("output_tokens", "generated_tokens", "generated_tokens_total"),
        ):
            value = usage.get(key)
            if type(value) is int and value >= 0:
                setattr(self, name, value)
                setattr(self, total, (getattr(self, total) or 0) + value)

    def ollama_evaluation_usage(self, metadata: dict):
        def count(name):
            value = metadata.get(name)
            return value if type(value) is int and value >= 0 else None

        reason = metadata.get("done_reason")
        if isinstance(reason, str):
            self.provider_reason = reason if reason in ("stop", "length", "load", "unload") else "other"
        self.prompt_tokens = count("prompt_eval_count")
        self.generated_tokens = count("eval_count")
        for name, value in (("prompt_tokens_total", self.prompt_tokens), ("generated_tokens_total", self.generated_tokens)):
            if value is not None:
                setattr(self, name, (getattr(self, name) or 0) + value)
        if self.prompt_tokens is not None or self.generated_tokens is not None:
            self.token_source = "ollama"
        duration = count("eval_duration")
        if self.generated_tokens is not None and duration:
            self.tokens_per_second = round(self.generated_tokens * 1_000_000_000 / duration, 2)

    def failure(self, status: int):
        self.outcome, self.error_code = {
            422: ("error", "CONTEXT_BUDGET_EXCEEDED"),
            503: ("error", "AI_SERVICE_UNAVAILABLE"),
            504: ("timeout", "GENERATION_TIMEOUT"),
        }.get(status, ("error", "INTERNAL_ERROR"))

    async def report_activity(self, activity: ChatActivity) -> None:
        if self.activity_sink is not None:
            await self.activity_sink(activity)

    def emit(self):
        logger.info("%s", json.dumps({
            "event": "ai_generation", "service": "fastapi", "request_id": self.request_id,
            "streaming": self.streaming, "input_messages": self.input_messages,
            "context_utf16_units": self.context_utf16_units, "ttft_ms": self.first_text_ms,
            "duration_ms": round((monotonic() - self.started) * 1000, 2),
            "outcome": self.outcome, "error_code": self.error_code, "provider_completion_reason": self.provider_reason,
            "estimated_prompt_tokens": self.estimated_prompt_tokens,
            "selected_messages": self.selected_messages,
            "prompt_token_delta": (
                self.prompt_tokens - self.estimated_prompt_tokens
                if self.prompt_tokens is not None and self.estimated_prompt_tokens is not None else None
            ),
            "prompt_tokens": self.prompt_tokens, "generated_tokens": self.generated_tokens,
            "inference_rounds": self.inference_rounds,
            "tool_calls": len(self.tool_events),
            "evidence_route": self.evidence_route,
            "tool_events": self.tool_events,
            "tool_limit": self.tool_limit,
            "citations": self.citation_stats,
            "prompt_tokens_total": self.prompt_tokens_total,
            "generated_tokens_total": self.generated_tokens_total,
            "tokens_per_second": self.tokens_per_second,
            "token_source": self.token_source,
        }))
