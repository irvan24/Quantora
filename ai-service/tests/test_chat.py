import asyncio
import json
from functools import partial
from unittest.mock import AsyncMock

import httpx
import pytest
from pydantic import ValidationError
from fastapi.testclient import TestClient

from app.core.config import Settings
from app.main import app
from app.routers import chat as chat_router
from app.services import chat_service

MESSAGES = [{"role": "user", "content": "Confidential prompt"}]


@pytest.fixture
def client():
    with TestClient(app) as client:
        yield client


@pytest.mark.parametrize(
    ("messages", "location"),
    [
        ([], ["body", "messages"]),
        ([{"role": "user", "content": ""}], ["body", "messages", 0, "content"]),
        (
            [*MESSAGES, {"role": "assistant", "content": " \t\n\u00a0"}],
            ["body", "messages", 1, "content"],
        ),
        ([{"role": "system", "content": "secret-input"}], ["body", "messages", 0, "role"]),
    ],
)
def test_invalid_messages(client, monkeypatch, messages, location):
    generate = AsyncMock()
    monkeypatch.setattr(chat_router.chat_service, "generate_response", generate)

    response = client.post("/chat", json={"messages": messages})

    assert response.status_code == 422
    error = response.json()["detail"][0]
    assert error["loc"] == location
    assert "input" not in error
    assert "secret-input" not in response.text
    generate.assert_not_awaited()


def mock_ollama(monkeypatch, handler):
    transport = httpx.MockTransport(handler)
    monkeypatch.setattr(
        chat_service, "ChatOllama",
        partial(chat_service.ChatOllama, async_client_kwargs={"transport": transport}),
    )
    service = chat_service.ChatService()
    monkeypatch.setattr(chat_router, "chat_service", service)
    return service


def test_chat_preserves_history(client, monkeypatch):
    messages = [
        {"role": "user", "content": "  Bonjour  "},
        {"role": "assistant", "content": "Bonjour !"},
        {"role": "user", "content": "Et ensuite ?"},
    ]

    def reply(request):
        assert request.url.path == "/api/chat"
        payload = json.loads(request.content)
        assert payload["messages"][0]["role"] == "system"
        assert [
            {"role": message["role"], "content": message["content"]}
            for message in payload["messages"][1:]
        ] == messages
        return httpx.Response(
            200,
            json={
                "model": "qwen3:8b",
                "message": {"role": "assistant", "content": "Suite."},
                "done": True,
            },
        )

    mock_ollama(monkeypatch, reply)

    response = client.post("/chat", json={"messages": messages})

    assert response.status_code == 200
    assert response.json() == {"response": "Suite."}


@pytest.mark.parametrize(
    ("failure", "status_code", "detail"),
    [
        (httpx.ConnectError, 503, "Ollama is unavailable"),
        (httpx.ReadTimeout, 504, "Chat generation timed out"),
        (RuntimeError, 500, "Chat generation failed"),
    ],
)
def test_generation_errors(client, monkeypatch, caplog, failure, status_code, detail):
    def fail(_request):
        raise failure("secret-upstream-error")

    mock_ollama(monkeypatch, fail)

    response = client.post("/chat", json={"messages": MESSAGES})

    assert response.status_code == status_code
    assert response.json() == {"detail": detail}
    assert [record for record in caplog.records if record.name == "app.routers.chat"]
    for secret in ("secret-upstream-error", MESSAGES[0]["content"]):
        assert secret not in response.text
        assert secret not in caplog.text


def test_generation_deadline_cancels_ollama(client, monkeypatch):
    monkeypatch.setenv("LLM_TIMEOUT_SECONDS", "0.05")
    monkeypatch.setattr(chat_service, "settings", Settings(_env_file=None))
    cancelled = False

    async def slow_reply(_request):
        nonlocal cancelled
        try:
            await asyncio.Future()
        finally:
            cancelled = True

    service = mock_ollama(monkeypatch, slow_reply)

    response = client.post("/chat", json={"messages": MESSAGES})

    assert service.timeout_seconds == 0.05
    assert response.status_code == 504
    assert cancelled


def test_ollama_http_error_is_sanitized(client, monkeypatch, caplog):
    def fail(_request):
        return httpx.Response(500, json={"error": "secret-ollama-response"})

    mock_ollama(monkeypatch, fail)

    response = client.post("/chat", json={"messages": MESSAGES})

    assert response.status_code == 500
    assert response.json() == {"detail": "Chat generation failed"}
    assert "secret-ollama-response" not in caplog.text


@pytest.mark.parametrize("value", ["0", "-1", "inf", "nan"])
def test_invalid_timeout_configuration(monkeypatch, value):
    monkeypatch.setenv("LLM_TIMEOUT_SECONDS", value)

    with pytest.raises(ValidationError, match="llm_timeout_seconds"):
        Settings(_env_file=None)
