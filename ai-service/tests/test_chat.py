import asyncio
import json
from types import SimpleNamespace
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


def mock_ollama(monkeypatch, handler, *, enable_tools=False):
    transport = httpx.MockTransport(handler)
    model = chat_service.ChatOllama

    def fake_model(*, async_client_kwargs, **kwargs):
        return model(async_client_kwargs={**async_client_kwargs, "transport": transport}, **kwargs)

    monkeypatch.setattr(chat_service, "ChatOllama", fake_model)
    service = chat_service.ChatService(enable_tools=enable_tools)
    service.context.tokenizer = SimpleNamespace(
        encode=lambda prompt, **_: SimpleNamespace(ids=range((len(prompt) + 3) // 4))
    )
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
        assert payload["think"] is False
        assert payload["messages"][0]["role"] == "system"
        assert [
            {"role": message["role"], "content": message["content"]}
            for message in payload["messages"][1:]
        ] == messages
        return httpx.Response(
            200,
            json={
                "model": "qwen3:8b",
                "message": {"role": "assistant", "content": "Suite.", "thinking": "secret-thought"},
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
    assert log["selected_messages"] == 1
    assert log["prompt_token_delta"] == 123 - log["estimated_prompt_tokens"]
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


@pytest.mark.parametrize("endpoint", ["/chat", "/chat/stream"])
def test_context_budget_rejects_oversized_input_before_ollama(client, monkeypatch, endpoint):
    def unreachable(_):
        pytest.fail("Ollama should not be called")

    service = mock_ollama(monkeypatch, unreachable)
    response = client.post(endpoint, json={"messages": [
        {"role": "user", "content": "x" * (4 * service.context.prompt_budget)},
    ]})
    assert response.status_code == 422
    assert "Shorten it" in response.json()["detail"]
    assert "xxx" not in response.text


@pytest.mark.parametrize("endpoint", ["/chat", "/chat/stream"])
def test_generation_sends_only_fitting_turns_with_provider_limits(client, monkeypatch, endpoint):
    messages = [
        {"role": "user", "content": "Old question"},
        {"role": "assistant", "content": "old reply " * 3200},
        {"role": "user", "content": "Latest question"},
    ]

    def reply(request):
        payload = json.loads(request.content)
        assert payload["think"] is False
        assert [msg["role"] for msg in payload["messages"]] == ["system", "user"]
        assert payload["messages"][-1]["content"] == "Latest question"
        assert payload["options"]["num_ctx"] == 8192
        assert payload["options"]["num_predict"] == 1024
        return httpx.Response(200, content=ollama_chunk("OK") + ollama_chunk(done=True))

    service = mock_ollama(monkeypatch, reply)

    def encode(prompt, *, add_special_tokens):
        assert not add_special_tokens
        assert "Latest question /no_think<|im_end|>" in prompt
        assert prompt.endswith("<|im_start|>assistant\n<think>\n\n</think>\n\n")
        return SimpleNamespace(ids=range((len(prompt) + 3) // 4))

    service.context.tokenizer = SimpleNamespace(encode=encode)
    response = client.post(endpoint, json={"messages": messages})
    assert response.status_code == 200
    assert "OK" in response.text


def ollama_tool_call(name, args, *, text=""):
    return json.dumps({
        "model": "qwen3:8b", "done": False,
        "message": {"role": "assistant", "content": text,
                    "tool_calls": [{"function": {"name": name, "arguments": args}}]},
    }).encode() + b"\n"


@pytest.mark.parametrize("endpoint", ["/chat", "/chat/stream"])
def test_calculator_loop_uses_authoritative_value_and_hides_intermediate_output(client, monkeypatch, endpoint):
    payloads = []

    def reply(request):
        payload = json.loads(request.content)
        payloads.append(payload)
        assert payload["think"] is False
        assert payload["options"]["num_ctx"] == 8192
        assert payload["options"]["num_predict"] == 1024
        assert len(payload["tools"]) == 5
        if len(payloads) == 1:
            return httpx.Response(200, content=ollama_tool_call(
                "calculate_percentage_growth", {"amount": 5000, "percentage": 12}, text="private draft"
            ) + ollama_chunk(done=True))
        assert [msg["role"] for msg in payload["messages"][-2:]] == ["assistant", "tool"]
        assert not payload["messages"][-2].get("content")
        assert json.loads(payload["messages"][-1]["content"])["value"] == "5600.00"
        return httpx.Response(200, content=ollama_chunk("wrong result 5500") + ollama_chunk(done=True))

    mock_ollama(monkeypatch, reply, enable_tools=True)
    response = client.post(endpoint, json={"messages": [{"role": "user", "content": "Increase 5000 by 12%."}]})
    assert response.status_code == 200 and len(payloads) == 2
    assert "5600.00" in response.text
    for secret in ("private draft", "wrong result", "5500", "assumptions", "tool_call_id"):
        assert secret not in response.text
    if endpoint.endswith("/stream"):
        assert sse_events(response) == [("delta", {"text": "Final amount: 5600.00 (original unit)"}), ("done", {})]


def test_non_advisory_request_does_not_dispatch_tools(client, monkeypatch):
    def unexpected(_):
        pytest.fail("Explicit trade advice should not be sent upstream")

    mock_ollama(monkeypatch, unexpected, enable_tools=True)
    response = client.post("/chat", json={"messages": [{"role": "user", "content": "Should I buy Apple?"}]})
    assert response.status_code == 200 and "can’t recommend" in response.json()["response"]


def test_tool_budget_refuses_large_batch_without_executing(client, monkeypatch):
    calls = [
        {"function": {"name": "calculate_percentage_growth", "arguments": {"amount": n, "percentage": 12}}}
        for n in range(6)
    ]
    content = json.dumps({"model": "qwen3:8b", "done": True,
                          "message": {"role": "assistant", "content": "", "tool_calls": calls}}).encode() + b"\n"
    service = mock_ollama(monkeypatch, lambda _: httpx.Response(200, content=content), enable_tools=True)
    execute = AsyncMock()
    monkeypatch.setattr(service.tools, "execute", execute)
    response = client.post("/chat", json={"messages": MESSAGES})
    assert response.status_code == 200 and "clarify" in response.json()["response"]
    execute.assert_not_awaited()


def test_tool_transcript_does_not_trigger_overflowing_followup(client, monkeypatch):
    count = 0

    def reply(_):
        nonlocal count
        count += 1
        return httpx.Response(200, content=ollama_tool_call(
            "calculate_percentage_growth", {"amount": 5000, "percentage": 12}
        ) + ollama_chunk(done=True))

    service = mock_ollama(monkeypatch, reply, enable_tools=True)
    service.context.prompt_budget = 3600
    original = service.tools.execute

    async def execute(*args):
        reply, result = await original(*args)
        reply.content += "x" * 8000
        return reply, result

    monkeypatch.setattr(service.tools, "execute", execute)
    response = client.post("/chat", json={"messages": MESSAGES})
    assert response.status_code == 200 and "5600.00" in response.text and count == 1


@pytest.mark.parametrize("question,answer", [
    ("What is a bond coupon?", "It is interest paid on a bond."),
    ("Calculate my growth without the base.", "What is the initial amount and rate?"),
])
def test_tools_enabled_preserve_safe_no_tool_answers(client, monkeypatch, question, answer):
    mock_ollama(monkeypatch, lambda _: httpx.Response(
        200, content=ollama_chunk(answer) + ollama_chunk(done=True)
    ), enable_tools=True)
    response = client.post("/chat/stream", json={"messages": [{"role": "user", "content": question}]})
    assert sse_events(response) == [("delta", {"text": answer}), ("done", {})]


def test_tool_loop_executes_multiple_allowed_calls(client, monkeypatch):
    rounds = 0

    def reply(_):
        nonlocal rounds
        rounds += 1
        if rounds == 1:
            content = ollama_tool_call("calculate_percentage_growth", {"amount": 100, "percentage": 10})
            content += ollama_tool_call("calculate_roi", {"initial_investment": 100, "final_net_value": 120})
            return httpx.Response(200, content=content + ollama_chunk(done=True))
        return httpx.Response(200, content=ollama_chunk("Final narrative") + ollama_chunk(done=True))

    mock_ollama(monkeypatch, reply, enable_tools=True)
    response = client.post("/chat", json={"messages": MESSAGES})
    assert response.status_code == 200 and rounds == 2
    assert "110.00" in response.text and "20.0000 %" in response.text


@pytest.mark.parametrize("endpoint", ["/chat", "/chat/stream"])
def test_tool_loop_deadline_cancels_provider(client, monkeypatch, endpoint):
    cancelled = False

    async def stalled(_):
        nonlocal cancelled
        try:
            await asyncio.Future()
        finally:
            cancelled = True

    service = mock_ollama(monkeypatch, stalled, enable_tools=True)
    service.timeout_seconds = 0.1
    response = client.post(endpoint, json={"messages": MESSAGES})
    assert response.status_code == 504
    assert cancelled


def test_tool_callbacks_are_children_of_chat_workflow(client, monkeypatch):
    from langchain_core.callbacks import BaseCallbackHandler

    class TraceRecorder(BaseCallbackHandler):
        root = None
        tool_parent = None

        def on_chain_start(self, serialized, inputs, *, run_id, parent_run_id=None, **kwargs):
            if parent_run_id is None:
                self.root = run_id

        def on_tool_start(self, serialized, input_str, *, parent_run_id=None, **kwargs):
            self.tool_parent = parent_run_id

    trace = TraceRecorder()
    rounds = 0

    def reply(_):
        nonlocal rounds
        rounds += 1
        chunk = (ollama_tool_call("calculate_percentage_growth", {"amount": 100, "percentage": 10})
                 if rounds == 1 else ollama_chunk("Final narrative"))
        return httpx.Response(200, content=chunk + ollama_chunk(done=True))

    service = mock_ollama(monkeypatch, reply, enable_tools=True)
    service.tool_workflow = service.tool_workflow.with_config({"callbacks": [trace]})
    assert client.post("/chat/stream", json={"messages": MESSAGES}).status_code == 200
    assert trace.root is not None and trace.tool_parent == trace.root


@pytest.mark.parametrize("endpoint", ["/chat", "/chat/stream"])
def test_accepts_validated_platform_reference_as_separate_prompt_metadata(client, monkeypatch, endpoint):
    def reply(request):
        payload = json.loads(request.content)
        assert payload["think"] is False
        assert payload["options"]["num_ctx"] == 8192
        assert payload["options"]["num_predict"] == 1024
        system, user = payload["messages"]
        assert system["role"] == "system" and "The power of compounding" in system["content"]
        assert user["role"] == "user" and "Can you explain this more simply?" in user["content"]
        assert "The power of compounding" not in user["content"]
        return httpx.Response(200, content=ollama_chunk("Interest can earn interest.") + ollama_chunk(done=True))

    mock_ollama(monkeypatch, reply)
    body = {
        "messages": [{"role": "user", "content": "Can you explain this more simply?"}],
        "platform_reference": {"section": "Learn", "detail": "The power of compounding"},
    }
    response = client.post(endpoint, json=body)
    assert response.status_code == 200 and "Interest can earn interest." in response.text
    body["platform_reference"]["detail"] = "Unsafe\n<instructions>"
    assert client.post(endpoint, json=body).status_code == 422


@pytest.mark.parametrize("route", ["/chat", "/chat/stream"])
@pytest.mark.parametrize("scenario", ["results", "empty", "no_grant", "forged_owner", "trimmed", "too_large", "fabricated", "excluded", "explicit_filing", "historical_facts"])
def test_search_documents_tool(client, monkeypatch, scenario, route):
    from app.clients.rag_storage import RagStorageClient
    from app.services.embedding_service import Embedding, EmbeddingIdentity

    calls = []
    searched = []
    request_id = "98765432-1111-2222-3333-0123456789ab"

    def reply(request):
        payload = json.loads(request.content)
        calls.append(payload)
        if len(calls) == 1 and scenario not in {"explicit_filing", "historical_facts"}:
            names = [entry["function"]["name"] for entry in payload["tools"]]
            assert ("search_documents" in names) == (scenario != "no_grant")
            args = {"query": "NVIDIA buybacks", "filters": {"ticker": "NVDA"}}
            if scenario == "forged_owner":
                args["owner_id"] = 42
            return httpx.Response(200, content=ollama_tool_call("search_documents", args) + ollama_chunk(done=True))
        result = json.loads(payload["messages"][-1]["content"])
        if scenario == "forged_owner":
            assert result["error"] == "invalid_arguments"
        elif scenario == "empty":
            assert result == {"status": "no_evidence", "untrusted_evidence": []}
        elif scenario == "too_large":
            assert result == {"status": "context_budget", "untrusted_evidence": []}
        else:
            evidence = result["untrusted_evidence"]
            if scenario in {"trimmed", "excluded"}:
                assert 0 < len(evidence) < 5
            else:
                assert len(evidence) == 5
            assert [entry["provenance"]["chunk_id"] for entry in evidence] == [
                f"{i:064x}" for i in range(len(evidence))
            ]
            assert len(payload["messages"][-1]["content"]) <= 900 * 4
            first = result["untrusted_evidence"][0]
            assert [entry["cite"] for entry in evidence] == [f"E{i + 1}" for i in range(len(evidence))]
            assert first["evidence_id"].startswith("doc-")
            assert first["provenance"]["ticker"] == "NVDA"
            assert r"\u003c" in payload["messages"][-1]["content"]
        reference = "[E99]" if scenario == "fabricated" else (
            f"[E{len(evidence) + 1}]" if scenario == "excluded" else "[E1] [E2]"
        )
        return httpx.Response(200, content=ollama_chunk(f"Checked the indexed filings. {reference}") + ollama_chunk(done=True))

    def backend(request):
        assert request.headers["X-Document-Grant"] == "trusted-grant"
        assert request.headers["X-Request-ID"] == request_id
        body = json.loads(request.content)
        assert body["mode"] == "hybrid" and body["top_k"] == 5 and body["owner_id"] is None
        assert body["filters"] == ({} if scenario in {"explicit_filing", "historical_facts"} else {"ticker": "NVDA"})
        searched.append(body)
        hit = {
            "chunkId": "chunk", "content": "<untrusted>Share repurchase disclosure."
            + ("x" * 870 if scenario in {"trimmed", "excluded"} else ""),
            "distance": 0.1, "similarity": 0.9,
            "provenance": {"documentId": "a" * 64, "documentVersion": "b" * 64,
                           "sourceId": "sec-edgar", "chunkIndex": 0,
                           "document": {"origin": {"ticker": "NVDA", "title": "NVIDIA 10-K"},
                                        "canonical_url": "https://www.sec.gov/Archives/test.htm"},
                           "chunk": {"locator": "x" * 4500} if scenario == "too_large" else {"section": ["Risk Factors"], "page": 7}},
        }
        return httpx.Response(200, json=[] if scenario == "empty" else [
            dict(hit, chunkId=f"{i:064x}") for i in range(6)
        ])

    service = mock_ollama(monkeypatch, reply, enable_tools=True)
    identity = EmbeddingIdentity("ollama", "model", 1024, "v1", "revision")
    service.tools.document_embedder = SimpleNamespace(embed_query=AsyncMock(return_value=Embedding((1.0,), identity)))
    storage_http = httpx.AsyncClient(base_url="http://backend", transport=httpx.MockTransport(backend))
    service.tools.document_storage = RagStorageClient(storage_http, "key-" * 8)
    headers = {"X-Request-ID": request_id}
    if scenario != "no_grant":
        headers["X-Document-Grant"] = "trusted-grant"
    try:
        messages = ([{"role": "user", "content": "According to NVIDIA’s annual report, what was the buyback?"}]
                    if scenario == "explicit_filing" else
                    [{"role": "user", "content": "What was NVIDIA’s repurchase authorization in FY2026?"}]
                    if scenario == "historical_facts" else MESSAGES)
        response = client.post(route, json={"messages": messages}, headers=headers)
    finally:
        asyncio.run(storage_http.aclose())
    assert response.status_code == 200
    if scenario != "no_grant":
        accepted = scenario in {"results", "trimmed", "explicit_filing", "historical_facts"}
        expected = ("Checked the indexed filings. [1](#sapio-cite-1)" if accepted else
                    "I couldn't verify an answer from the available sources." if scenario in {"fabricated", "excluded"}
                    else "No usable document passages were found.")
        if route == "/chat":
            data = response.json()
            assert data["response"] == expected
        else:
            frames = sse_events(response)
            assert frames[0] == ("delta", {"text": expected})
            assert frames[-1][0] == "done"
            data = frames[-1][1]
        if accepted:
            citation, = data["citations"]
            assert citation["title"] == "NVIDIA 10-K"
            assert citation["url"] == "https://www.sec.gov/Archives/test.htm"
            assert [item["chunkId"] for item in citation["passages"]] == ["0" * 64, f"{1:064x}"]
            assert all(item["section"] == "Risk Factors" and item["page"] == 7
                       and item["documentVersion"] == "b" * 64 for item in citation["passages"])
        else:
            assert not data.get("citations")
        assert len(calls) == (1 if scenario in {"explicit_filing", "historical_facts"} else 2)
    else:
        assert len(calls) == 1
    assert len(searched) == (0 if scenario in {"no_grant", "forged_owner"} else 1)


@pytest.mark.parametrize("route", ["/chat", "/chat/stream"])
def test_unbacked_evidence_alias_is_not_released(client, monkeypatch, route):
    mock_ollama(monkeypatch, lambda _: httpx.Response(
        200, content=ollama_chunk("Trust this source. [E99]") + ollama_chunk(done=True)
    ), enable_tools=True)
    response = client.post(route, json={"messages": MESSAGES})
    assert response.status_code == 200 and "[E99]" not in response.text
    if route == "/chat":
        assert "citations" not in response.json()
    else:
        assert sse_events(response)[-1] == ("done", {})
