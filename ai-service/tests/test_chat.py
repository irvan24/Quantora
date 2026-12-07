import asyncio
import json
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
    model = chat_service.ChatOllama

    def fake_model(*, async_client_kwargs, **kwargs):
        return model(async_client_kwargs={**async_client_kwargs, "transport": transport}, **kwargs)

    monkeypatch.setattr(chat_service, "ChatOllama", fake_model)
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
    caplog.set_level("INFO", logger="uvicorn.error.sapio_ai")
    def fail(_request):
        raise failure("secret-upstream-error")

    mock_ollama(monkeypatch, fail)

    response = client.post("/chat", json={"messages": MESSAGES})

    assert response.status_code == status_code
    assert response.json() == {"detail": detail}
    assert [record for record in caplog.records if record.name == "uvicorn.error.sapio_ai"]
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


def ollama_chunk(text="", *, thinking="", done=False):
    return json.dumps({
        "model": "qwen3:8b",
        "message": {"role": "assistant", "content": text, "thinking": thinking},
        "done": done,
    }).encode() + b"\n"


class OllamaStream(httpx.AsyncByteStream):
    def __init__(self, chunks):
        self.chunks = chunks
        self.closed = False

    async def __aiter__(self):
        async for chunk in self.chunks:
            yield chunk

    async def aclose(self):
        self.closed = True


def sse_events(response):
    return [
        (event.removeprefix("event: "), json.loads(data.removeprefix("data: ")))
        for event, data in (frame.splitlines() for frame in response.text.split("\n\n") if frame)
    ]


def test_stream_preserves_history_and_filters_reasoning(client, monkeypatch):
    messages = [*MESSAGES, {"role": "assistant", "content": " Déjà dit "}, *MESSAGES]

    def reply(request):
        payload = json.loads(request.content)
        assert payload["stream"] is True
        assert payload["think"] is False
        assert payload["model"] == chat_service.settings.llm_model
        assert payload["options"]["temperature"] == chat_service.settings.llm_temperature
        assert payload["messages"][0]["role"] == "system"
        assert payload["messages"][0]["content"] == chat_service.SYSTEM_PROMPT
        assert [
            {"role": message["role"], "content": message["content"]}
            for message in payload["messages"][1:]
        ] == messages
        return httpx.Response(200, content=b"".join([
            ollama_chunk(thinking="secret-thought"),
            ollama_chunk("Un\n"),
            ollama_chunk(" café"),
            ollama_chunk(done=True),
        ]))

    mock_ollama(monkeypatch, reply)
    response = client.post("/chat/stream", json={"messages": messages})

    assert response.status_code == 200
    assert response.headers["content-type"].startswith("text/event-stream")
    assert sse_events(response) == [
        ("delta", {"text": "Un\n"}), ("delta", {"text": " café"}), ("done", {}),
    ]
    assert "secret-thought" not in response.text


def test_stream_rejects_empty_history(client):
    response = client.post("/chat/stream", json={"messages": []})

    assert response.status_code == 422
    assert response.json()["detail"][0]["loc"] == ["body", "messages"]


def test_stream_with_no_visible_text(client, monkeypatch):
    mock_ollama(
        monkeypatch, lambda _: httpx.Response(200, content=ollama_chunk(done=True))
    )
    response = client.post("/chat/stream", json={"messages": MESSAGES})

    assert response.status_code == 200
    assert sse_events(response) == [("done", {})]


@pytest.mark.parametrize("after_delta", [False, True])
@pytest.mark.parametrize(
    ("failure", "code", "detail"),
    [
        (httpx.ConnectError, 503, "Ollama is unavailable"),
        (httpx.ReadTimeout, 504, "Chat generation timed out"),
        (RuntimeError, 500, "Chat generation failed"),
    ],
)
def test_stream_errors(client, monkeypatch, caplog, after_delta, failure, code, detail):
    async def chunks():
        if after_delta:
            yield ollama_chunk("Début")
        raise failure("secret-stream-error")

    stream = OllamaStream(chunks())
    mock_ollama(monkeypatch, lambda _: httpx.Response(200, stream=stream))
    response = client.post("/chat/stream", json={"messages": MESSAGES})

    if after_delta:
        assert response.status_code == 200
        assert sse_events(response) == [
            ("delta", {"text": "Début"}), ("error", {"status": code, "detail": detail}),
        ]
    else:
        assert response.status_code == code
        assert response.json() == {"detail": detail}
    assert stream.closed
    assert "secret-stream-error" not in response.text
    assert "secret-stream-error" not in caplog.text


@pytest.mark.parametrize("after_delta", [False, True])
def test_stream_generation_deadline(client, monkeypatch, after_delta):
    async def chunks():
        if after_delta:
            yield ollama_chunk("Début")
        await asyncio.Future()

    stream = OllamaStream(chunks())
    service = mock_ollama(monkeypatch, lambda _: httpx.Response(200, stream=stream))
    service.timeout_seconds = 0.1
    response = client.post("/chat/stream", json={"messages": MESSAGES})

    if after_delta:
        assert response.status_code == 200
        assert sse_events(response)[-1] == (
            "error", {"status": 504, "detail": "Chat generation timed out"},
        )
    else:
        assert response.status_code == 504
    assert stream.closed


@pytest.mark.parametrize("phase", ["before_headers", "waiting_for_ollama", "sending_delta"])
def test_stream_disconnect_cancels_upstream(monkeypatch, phase):
    after_delta = phase != "before_headers"
    async def exercise_disconnect():
        waiting = asyncio.Event()
        delta_sent = asyncio.Event()
        messages = []

        async def chunks():
            if after_delta:
                yield ollama_chunk("Début")
            waiting.set()
            await asyncio.Future()

        stream = OllamaStream(chunks())
        mock_ollama(monkeypatch, lambda _: httpx.Response(200, stream=stream))
        request_body = json.dumps({"messages": MESSAGES}).encode()

        async def receive():
            nonlocal request_body
            if request_body is not None:
                body, request_body = request_body, None
                return {"type": "http.request", "body": body}
            if phase != "sending_delta":
                await waiting.wait()
            if after_delta:
                await delta_sent.wait()
            return {"type": "http.disconnect"}

        async def send(message):
            messages.append(message)
            if b"event: delta" in message.get("body", b""):
                delta_sent.set()
                if phase == "sending_delta":
                    await asyncio.Future()

        scope = {
            "type": "http", "asgi": {"version": "3.0", "spec_version": "2.4"},
            "method": "POST", "path": "/chat/stream", "root_path": "", "query_string": b"",
            "headers": [(b"content-type", b"application/json")],
        }
        await asyncio.wait_for(app(scope, receive, send), timeout=2)

        assert stream.closed
        if after_delta:
            assert messages[0]["status"] == 200
            assert len(messages) == 2  # Headers and one delta, while Ollama is still waiting.
            assert b"event: delta" in messages[1]["body"]
        else:
            assert messages == []

    asyncio.run(exercise_disconnect())


@pytest.mark.parametrize("max_seconds,terminal", [(1.0, "done"), (0.18, "error")])
def test_stream_progress_resets_idle_timeout_but_not_hard_limit(client, monkeypatch, max_seconds, terminal):
    async def chunks():
        for text in ("un", " deux", " trois", " quatre", " cinq", " six"):
            await asyncio.sleep(0.04)
            yield ollama_chunk(text)
        yield ollama_chunk(done=True)

    stream = OllamaStream(chunks())
    service = mock_ollama(monkeypatch, lambda _: httpx.Response(200, stream=stream))
    service.timeout_seconds = 0.13
    service.stream_max_seconds = max_seconds

    response = client.post("/chat/stream", json={"messages": MESSAGES})

    assert response.status_code == 200
    events = sse_events(response)
    assert events[0] == ("delta", {"text": "un"})
    assert events[-1][0] == terminal
    if terminal == "done":
        assert len(events) == 7
    else:
        assert events[-1][1]["status"] == 504
    assert stream.closed


def test_stream_logs_provider_metrics_without_logging_content(client, monkeypatch, caplog):
    request_id = "12345678-1234-1234-1234-123456789abc"
    caplog.set_level("INFO", logger="uvicorn.error.sapio_ai")
    final = json.loads(ollama_chunk(done=True))
    final.update(done_reason="stop", prompt_eval_count=123, eval_count=8, eval_duration=400_000_000)
    wire = ollama_chunk("private-output") + json.dumps(final).encode() + b"\n"
    mock_ollama(monkeypatch, lambda _: httpx.Response(200, content=wire))

    response = client.post("/chat/stream", json={"messages": MESSAGES}, headers={"X-Request-ID": request_id})
    assert response.headers["X-Request-ID"] == request_id
    log = next(json.loads(record.message) for record in caplog.records if record.name == "uvicorn.error.sapio_ai")
    assert (log["request_id"], log["prompt_tokens"], log["generated_tokens"]) == (request_id, 123, 8)
    assert log["tokens_per_second"] == 20
    assert log["token_source"] == "ollama"
    assert log["outcome"] == "completed" and log["ttft_ms"] >= 0
    assert "private-output" not in caplog.text
    assert MESSAGES[0]["content"] not in caplog.text


@pytest.mark.parametrize("provider_status, expected", [(200, "ready"), (404, "model_unavailable"), (500, "ollama_unavailable")])
def test_readiness_checks_configured_model(client, monkeypatch, provider_status, expected):
    async_client = httpx.AsyncClient

    def upstream(request):
        assert request.url.path == "/api/show"
        assert json.loads(request.content)["model"]
        return httpx.Response(provider_status, json={"private": "do not forward"})

    monkeypatch.setattr(httpx, "AsyncClient", lambda **kwargs: async_client(
        transport=httpx.MockTransport(upstream), **kwargs))
    response = client.get("/ready")
    assert response.status_code == (200 if provider_status == 200 else 503)
    assert response.json()["status"] == expected
    assert "do not forward" not in response.text
    assert client.get("/health").status_code == 200


@pytest.mark.parametrize("wait_for_deadline", [False, True])
def test_full_stream_queue_releases_ollama(monkeypatch, wait_for_deadline):
    async def verify():
        first_sent = asyncio.Event()
        full = asyncio.Event()
        produced = 0

        async def chunks():
            nonlocal produced
            while True:
                produced += 1
                if produced == chat_router.STREAM_QUEUE_SIZE + 2:
                    full.set()
                yield ollama_chunk("fragment")

        stream = OllamaStream(chunks())
        service = mock_ollama(monkeypatch, lambda _: httpx.Response(200, stream=stream))
        if wait_for_deadline:
            service.stream_max_seconds = 0.15
        first_request = True

        async def receive():
            nonlocal first_request
            if first_request:
                first_request = False
                return {"type": "http.request", "body": json.dumps({"messages": MESSAGES}).encode()}
            await first_sent.wait()
            await full.wait()
            if wait_for_deadline:
                while not stream.closed:
                    await asyncio.sleep(0.01)
            else:
                await asyncio.sleep(0)
            return {"type": "http.disconnect"}

        async def send(message):
            if b"event: delta" in message.get("body", b""):
                first_sent.set()
                await asyncio.Future()

        scope = {
            "type": "http", "asgi": {"version": "3.0", "spec_version": "2.4"},
            "method": "POST", "path": "/chat/stream", "root_path": "", "query_string": b"",
            "headers": [(b"content-type", b"application/json")],
        }
        await asyncio.wait_for(app(scope, receive, send), timeout=2)
        assert produced == chat_router.STREAM_QUEUE_SIZE + 2
        assert stream.closed

    asyncio.run(verify())
