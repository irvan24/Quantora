import logging
from contextlib import ExitStack, contextmanager
from functools import cache

from langsmith import Client, agent_address, tracing_context

from app.core.config import settings

logger = logging.getLogger(__name__)


def _trace_error(_error: Exception) -> None:
    logger.warning("LangSmith tracing failed")


def _safe_data(data: dict) -> dict:
    if "error" in data:
        return {"error": "Generation failed"}
    return {key: data[key] for key in ("request_id", "route") if key in data}


class _TraceClient(Client):
    def create_run(self, *args, **kwargs):
        # Serialized PromptTemplate manifests may contain the system prompt.
        kwargs.pop("serialized", None)
        kwargs.pop("attachments", None)
        try:
            super().create_run(*args, **kwargs)
        except Exception as exc:
            _trace_error(exc)

    def update_run(self, *args, **kwargs):
        kwargs.pop("attachments", None)
        try:
            super().update_run(*args, **kwargs)
        except Exception as exc:
            _trace_error(exc)


@cache
def _client(endpoint: str, api_key: str) -> Client:
    return _TraceClient(
        api_url=endpoint,
        api_key=api_key,
        hide_inputs=True,
        hide_outputs=True,
        anonymizer=_safe_data,
        omit_traced_runtime_info=True,
        tracing_error_callback=_trace_error,
        tracing_mode="langsmith",
        timeout_ms=3000,
    )


@contextmanager
def chat_trace(request_id: str, route: str):
    key = settings.langsmith_api_key
    if settings.langsmith_tracing and key and key.get_secret_value().strip():
        with ExitStack() as stack:
            try:
                stack.enter_context(tracing_context(
                    enabled=True,
                    address=agent_address(settings.langsmith_agent_id, settings.langsmith_agent_environment),
                    client=_client(settings.langsmith_endpoint, key.get_secret_value()),
                    metadata={"request_id": request_id, "route": route},
                ))
            except Exception as exc:
                _trace_error(exc)
            else:
                yield
                return

    # Prevent LangChain's ambient tracing settings from enabling unredacted chat traces.
    with tracing_context(enabled=False):
        yield
