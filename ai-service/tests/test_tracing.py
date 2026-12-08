from unittest.mock import Mock

import pytest
from langsmith import get_tracing_context
from pydantic import SecretStr

from app.core import tracing
from app.core.config import Settings


@pytest.mark.parametrize("route", ["/chat", "/chat/stream"])
def test_chat_trace_uses_agent_address_and_safe_metadata(monkeypatch, route):
    monkeypatch.setattr(tracing, "settings", Settings(
        _env_file=None, langsmith_tracing=True, langsmith_api_key=SecretStr("synthetic-key"),
    ))
    client = Mock()
    monkeypatch.setattr(tracing, "_client", Mock(return_value=client))

    with tracing.chat_trace("request-test", route):
        context = get_tracing_context()
        assert context["enabled"] is True
        assert context["address"] == {"kind": "AGENT", "id": "sapio-ai", "environment": "LOCAL"}
        assert context["metadata"] == {"request_id": "request-test", "route": route}
        assert context["client"] is client

    assert get_tracing_context()["client"] is not client


@pytest.mark.parametrize("enabled,key", [(False, "synthetic-key"), (True, None), (True, " ")])
def test_disabled_and_missing_key_do_not_construct_client(monkeypatch, enabled, key):
    monkeypatch.setattr(tracing, "settings", Settings(
        _env_file=None, langsmith_tracing=enabled, langsmith_api_key=key,
    ))
    client = Mock()
    monkeypatch.setattr(tracing, "_client", client)
    with tracing.chat_trace("request-test", "/chat"):
        assert get_tracing_context()["enabled"] is False
    client.assert_not_called()


def test_trace_initialization_failure_is_sanitized_and_chat_can_continue(monkeypatch, caplog):
    monkeypatch.setattr(tracing, "settings", Settings(
        _env_file=None, langsmith_tracing=True, langsmith_api_key="synthetic-key",
    ))
    monkeypatch.setattr(tracing, "_client", Mock(side_effect=RuntimeError("synthetic-key")))
    with tracing.chat_trace("request-test", "/chat"):
        assert get_tracing_context()["enabled"] is False
    assert "LangSmith tracing failed" in caplog.text
    assert "synthetic-key" not in caplog.text


def test_trace_client_drops_serialized_content_and_sanitizes_errors(monkeypatch, caplog):
    create = Mock(side_effect=RuntimeError("synthetic-key"))
    update = Mock()
    monkeypatch.setattr(tracing.Client, "create_run", create)
    monkeypatch.setattr(tracing.Client, "update_run", update)
    client = object.__new__(tracing._TraceClient)

    client.create_run("PromptTemplate", {}, "prompt", serialized={"private": "prompt"}, attachments={"a": "private"})
    client.update_run("run", attachments={"b": "private"})
    assert create.call_args.kwargs == {}
    assert update.call_args.kwargs == {}
    assert tracing._safe_data({"error": "private"}) == {"error": "Generation failed"}
    assert tracing._safe_data({"request_id": "id", "prompt": "private"}) == {"request_id": "id"}
    assert "synthetic-key" not in caplog.text
