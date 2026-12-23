import asyncio
from concurrent.futures import ThreadPoolExecutor
from threading import Event
from types import SimpleNamespace
from unittest.mock import AsyncMock

import pytest
from botocore.exceptions import ClientError
from langchain_core.messages import AIMessage

from app.core.config import Settings
from app.services import bedrock
from app.workflows.deep_research.research import ResearchRuntime
from app.workflows.deep_research.state import Plan


@pytest.mark.parametrize("profile", [None, "sapio-dev"])
def test_bedrock_configuration_keeps_aws_credential_chain(monkeypatch, profile):
    def constructor(**kwargs):
        assert kwargs["model"] == "eu.amazon.nova-lite-v1:0"
        assert kwargs["region_name"] == "eu-west-3"
        assert kwargs["credentials_profile_name"] == profile
        assert not any(key.startswith("aws_") for key in kwargs)
        assert kwargs["config"].retries["total_max_attempts"] == 1
        assert kwargs["config"].read_timeout == 60
        def register(event, callback):
            assert event == "after-call.bedrock-runtime.ConverseStream"
            assert callback == bedrock.capture_stream

        return SimpleNamespace(client=SimpleNamespace(meta=SimpleNamespace(
            events=SimpleNamespace(register=register),
        )))

    monkeypatch.setattr(bedrock, "ChatBedrockConverse", constructor)
    bedrock.create_model(Settings(_env_file=None, bedrock_aws_profile=profile))


def test_inline_nova_reasoning_never_reaches_visible_text():
    visible = bedrock.VisibleText()
    fragments = ["Bon", "jour<th", "inking>raison privée</thi", "nking> !"]
    assert "".join(visible.feed(text) for text in fragments) + visible.feed("", final=True) == "Bonjour !"


@pytest.mark.parametrize("code,error_type", [
    ("AccessDeniedException", bedrock.BedrockUnavailableError),
    ("ThrottlingException", bedrock.BedrockUnavailableError),
    ("ModelTimeoutException", bedrock.GenerationTimeoutError),
    ("ValidationException", RuntimeError),
])
def test_aws_errors_are_classified_and_sanitized(code, error_type, caplog):
    with pytest.raises(error_type) as caught, bedrock.translate_bedrock_errors():
        raise ClientError({"Error": {"Code": code, "Message": "private provider detail"}}, "Converse")
    assert "private provider detail" not in str(caught.value)
    assert "private provider detail" not in caplog.text


@pytest.mark.parametrize("arrives_late", [False, True])
def test_cancelled_consumer_closes_sdk_stream_even_if_headers_arrive_late(arrives_late):
    async def verify():
        entered, close, release = Event(), Event(), Event()

        def provider():
            entered.set()
            assert release.wait(2)
            bedrock.capture_stream({"stream": SimpleNamespace(close=close.set)})

        with ThreadPoolExecutor(max_workers=1) as executor:
            async with bedrock.close_upstream_on_exit():
                from contextvars import copy_context
                future = executor.submit(copy_context().run, provider)
                assert await asyncio.to_thread(entered.wait, 1)
                if not arrives_late:
                    release.set()
                    await asyncio.wrap_future(future)
            release.set()
            await asyncio.wrap_future(future)
            assert close.is_set()

    asyncio.run(verify())


def test_deep_research_uses_bedrock_limit_and_validates_json():
    async def verify():
        model = SimpleNamespace(ainvoke=AsyncMock(return_value=AIMessage(
            content='```json\n{"decision":"clarify","objective":"Clarifier","tasks":[]}\n```',
            usage_metadata={"input_tokens": 23, "output_tokens": 13, "total_tokens": 36},
        )))
        budget = SimpleNamespace(reserve=AsyncMock(), reconcile_tokens=AsyncMock())
        context = SimpleNamespace(count_tokens=lambda text: 100, prompt_budget=8000)
        runtime = ResearchRuntime(SimpleNamespace(llm=model, context=context), budget, "r", None, None)
        assert (await runtime.model("plan", "Plan.", "Fictional entity", schema=Plan, output=200)).decision == "clarify"
        messages = model.ainvoke.await_args.args[0]
        assert "Return only JSON matching this schema" in messages[0][1]
        assert model.ainvoke.await_args.kwargs == {"max_tokens": 200}
        budget.reconcile_tokens.assert_awaited_once_with("plan", 23, 13)

    asyncio.run(verify())
