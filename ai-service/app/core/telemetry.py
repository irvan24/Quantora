import json
import logging
from collections.abc import Awaitable, Callable
from dataclasses import dataclass, field
from decimal import Decimal, InvalidOperation
from enum import StrEnum
from time import monotonic
from uuid import UUID, uuid4

from app.schemas.chat import ChatMessage, Entity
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


PUBLIC_TOOL_NAMES = frozenset({
    "inspect_filing", "search_documents", "search_company", "get_company_profile",
    "get_financial_statements", "inspect_fiscal_years", "inspect_business",
    "search_learn", "read_learn", "show_learn_resources", "web_search", "web_extract",
    "calculate_percentage_growth", "calculate_percentage_change", "calculate_compound_growth",
    "calculate_cagr", "calculate_roi", "calculate_difference",
})
OK_TOOL_STATUSES = frozenset({
    "ok", "available", "success", "missing_metric", "no_evidence", "no_passages", "already_in_context",
})


@dataclass(frozen=True)
class PublicTool:
    name: str
    status: str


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
    tool_sink: Callable[[PublicTool], Awaitable[None]] | None = field(default=None, repr=False)
    language: str = field(default="en", repr=False)
    public_financials: object | None = field(default=None, repr=False)
    entities: list[Entity] = field(default_factory=list, repr=False)
    focus: int = 0
    local_read: bool = False
    platform_titles: tuple[str, ...] = field(default=(), repr=False)
    platform_reference: str = field(default="", repr=False)
    platform_symbol: str | None = field(default=None, repr=False)
    platform_exchange: str | None = field(default=None, repr=False)
    platform_section: str | None = field(default=None, repr=False)
    platform_detail: str | None = field(default=None, repr=False)
    restricted: bool = False
    evidence_route: str | None = None
    document_grant: str | None = field(default=None, repr=False)
    web_search_allowed: bool = True
    web_access: str | None = None
    web_remaining: int | None = None
    financial_grant: str | None = field(default=None, repr=False)
    learn_grant: str | None = field(default=None, repr=False)
    learn_selection: list[str] = field(default_factory=list, repr=False)
    financial_sequence: int = 0
    financial_evidence: list[dict] = field(default_factory=list, repr=False)
    citations: list["Citation"] = field(default_factory=list, repr=False)
    citation_stats: dict = field(default_factory=dict)
    evidence_ledger: dict[str, dict] = field(default_factory=dict, repr=False)
    prior_evidence: list[dict] = field(default_factory=list, repr=False)
    tool_events: list[dict] = field(default_factory=list)
    offered_tools: list[str] = field(default_factory=list)
    selected_tools: list[str] = field(default_factory=list)
    inference_rounds: int = 0
    tool_limit: str | None = None
    document_intent: str | None = None
    prompt_tokens_total: int | None = None
    generated_tokens_total: int | None = None
    reasoning_tokens_total: int | None = None
    provider_cost_usd: Decimal | None = None
    provider_cost_reports: int = 0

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
        deepinfra = metadata.get("sapio_provider") == "deepinfra"
        if deepinfra and isinstance(metadata.get("provider_cost_usd"), str):
            try:
                cost = Decimal(metadata["provider_cost_usd"])
                if cost.is_finite() and 0 <= cost < 1000:
                    self.provider_cost_usd = (self.provider_cost_usd or Decimal(0)) + cost
                    self.provider_cost_reports += 1
            except InvalidOperation:
                pass
        if usage is None:
            return
        self.token_source = "deepinfra" if deepinfra else "bedrock"
        reasoning = (usage.get("output_token_details") or {}).get("reasoning")
        if type(reasoning) is int and reasoning >= 0:
            self.reasoning_tokens_total = (self.reasoning_tokens_total or 0) + reasoning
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

    async def report_tool(self, name: str, status: str) -> None:
        if self.tool_sink is None or name not in PUBLIC_TOOL_NAMES:
            return
        public = "running" if status == "running" else "ok" if status in OK_TOOL_STATUSES else "error"
        await self.tool_sink(PublicTool(name, public))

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
            "offered_tools": self.offered_tools,
            "selected_tools": self.selected_tools,
            "retrieved_passages": self.citation_stats.get("retrieved"),
            "transmitted_passages": self.citation_stats.get("in_context"),
            "cited_passages": self.citation_stats.get("valid"),
            "web_access": self.web_access,
            "evidence_route": self.evidence_route, "document_intent": self.document_intent,
            "restricted": self.restricted,
            "tool_events": self.tool_events,
            "tool_limit": self.tool_limit,
            "citations": self.citation_stats,
            "prompt_tokens_total": self.prompt_tokens_total,
            "generated_tokens_total": self.generated_tokens_total,
            "tokens_per_second": self.tokens_per_second,
            "reasoning_tokens_total": self.reasoning_tokens_total,
            "provider_cost_usd": str(self.provider_cost_usd) if self.provider_cost_usd is not None else None,
            "provider_cost_reports": self.provider_cost_reports,
            "token_source": self.token_source,
        }))
