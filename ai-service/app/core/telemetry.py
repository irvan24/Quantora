import json
import logging
from dataclasses import dataclass, field
from time import monotonic
from uuid import UUID, uuid4

from app.schemas.chat import ChatMessage

logger = logging.getLogger("uvicorn.error.sapio_ai")


def correlation_id(value: str | None) -> str:
    if value and len(value) == 36:
        try:
            return str(UUID(value))
        except ValueError:
            pass
    return str(uuid4())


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
    prompt_tokens: int | None = None
    generated_tokens: int | None = None
    tokens_per_second: float | None = None

    @classmethod
    def begin(cls, request_id: str, streaming: bool, messages: list[ChatMessage]):
        size = sum(len(message.content.encode("utf-16-le", errors="surrogatepass")) // 2 for message in messages)
        return cls(request_id, streaming, len(messages), size)

    def first_text(self):
        if self.first_text_ms is None:
            self.first_text_ms = round((monotonic() - self.started) * 1000, 2)

    def provider(self, metadata: dict):
        def count(name):
            value = metadata.get(name)
            return value if type(value) is int and value >= 0 else None

        reason = metadata.get("done_reason")
        if isinstance(reason, str):
            self.provider_reason = reason if reason in ("stop", "length", "load", "unload") else "other"
        self.prompt_tokens = count("prompt_eval_count")
        self.generated_tokens = count("eval_count")
        duration = count("eval_duration")
        if self.generated_tokens is not None and duration:
            self.tokens_per_second = round(self.generated_tokens * 1_000_000_000 / duration, 2)

    def failure(self, status: int):
        self.outcome, self.error_code = {
            503: ("error", "AI_SERVICE_UNAVAILABLE"),
            504: ("timeout", "GENERATION_TIMEOUT"),
        }.get(status, ("error", "INTERNAL_ERROR"))

    def emit(self):
        logger.info("%s", json.dumps({
            "event": "ai_generation", "service": "fastapi", "request_id": self.request_id,
            "streaming": self.streaming, "input_messages": self.input_messages,
            "context_utf16_units": self.context_utf16_units, "ttft_ms": self.first_text_ms,
            "duration_ms": round((monotonic() - self.started) * 1000, 2),
            "outcome": self.outcome, "error_code": self.error_code, "provider_completion_reason": self.provider_reason,
            "prompt_tokens": self.prompt_tokens, "generated_tokens": self.generated_tokens,
            "tokens_per_second": self.tokens_per_second,
            "token_source": "ollama" if self.prompt_tokens is not None or self.generated_tokens is not None else None,
        }))
