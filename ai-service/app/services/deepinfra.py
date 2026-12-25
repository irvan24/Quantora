"""Async DeepInfra Chat Completions transport for the existing LangChain loop."""

import json
from collections.abc import AsyncIterator, Sequence
from decimal import Decimal
from typing import Any

import httpx
from langchain_core.language_models.chat_models import BaseChatModel, agenerate_from_stream
from langchain_core.messages import AIMessage, AIMessageChunk, BaseMessage, HumanMessage, SystemMessage, ToolMessage
from langchain_core.outputs import ChatGenerationChunk
from langchain_core.utils.function_calling import convert_to_openai_tool
from pydantic import Field

from app.core.config import Settings
from app.services.bedrock import BedrockUnavailableError, GenerationTimeoutError
from app.services.context_service import ContextBudgetError

BASE_URL = "https://api.deepinfra.com/v1/openai/"
MAX_STREAM_BYTES = 2_000_000


def create_deepinfra(settings: Settings) -> "DeepInfraChat":
    key = settings.deepinfra_api_key
    if key is None or not key.get_secret_value().strip():
        raise ValueError("DEEPINFRA_API_KEY is required for DeepInfra")
    return DeepInfraChat(
        model=settings.deepinfra_model,
        max_tokens=settings.llm_max_output_tokens,
        temperature=settings.llm_temperature,
        reasoning_effort=settings.deepinfra_reasoning_effort,
        client=httpx.AsyncClient(
            base_url=BASE_URL, headers={"Authorization": f"Bearer {key.get_secret_value()}"},
            timeout=httpx.Timeout(settings.llm_timeout_seconds, connect=min(5, settings.llm_timeout_seconds)),
            # Retry a connection failure once. Never replay a submitted inference or partial stream.
            transport=httpx.AsyncHTTPTransport(retries=1, trust_env=False),
            follow_redirects=False, trust_env=False,
        ),
    )


def _message(message: BaseMessage) -> dict:
    if not isinstance(message.content, str):
        raise ValueError("Only text chat messages are supported")
    if isinstance(message, SystemMessage):
        return {"role": "system", "content": message.content}
    if isinstance(message, HumanMessage):
        return {"role": "user", "content": message.content}
    if isinstance(message, ToolMessage):
        return {"role": "tool", "content": message.content, "tool_call_id": message.tool_call_id}
    if isinstance(message, AIMessage):
        output = {"role": "assistant", "content": message.content}
        if message.tool_calls:
            output["tool_calls"] = [
                {"id": call["id"], "type": "function",
                 "function": {"name": call["name"], "arguments": json.dumps(call["args"], ensure_ascii=False)}}
                for call in message.tool_calls
            ]
        return output
    raise ValueError("Unsupported chat message role")


async def _events(response: httpx.Response) -> AsyncIterator[str]:
    """Decode bounded SSE records, including fragmented and multiline data."""
    data: list[str] = []
    size = 0
    async for line in response.aiter_lines():
        size += len(line.encode("utf-8")) + 1
        if size > MAX_STREAM_BYTES:
            raise ValueError("Oversized generation stream")
        if not line and data:
            yield "\n".join(data)
            data.clear()
        elif line.startswith("data:"):
            data.append(line[5:].removeprefix(" "))


def _usage(usage: dict) -> tuple[dict, str | None]:
    counts = [usage.get(field) for field in ("prompt_tokens", "completion_tokens")]
    if not all(type(count) is int and count >= 0 for count in counts):
        raise ValueError("Invalid token usage")
    input_tokens, output_tokens = counts
    info = {"input_tokens": input_tokens, "output_tokens": output_tokens,
            "total_tokens": input_tokens + output_tokens}
    details = usage.get("completion_tokens_details") or {}
    reasoning = details.get("reasoning_tokens")
    if type(reasoning) is int and 0 <= reasoning <= output_tokens:
        info["output_token_details"] = {"reasoning": reasoning}
    cost = usage.get("estimated_cost")
    if isinstance(cost, Decimal) and cost.is_finite() and 0 <= cost < 1000:
        return info, str(cost)
    if type(cost) is int and 0 <= cost < 1000:
        return info, str(cost)
    return info, None


class DeepInfraChat(BaseChatModel):
    model: str
    max_tokens: int
    temperature: float
    reasoning_effort: str
    client: httpx.AsyncClient = Field(exclude=True, repr=False)

    @property
    def _llm_type(self) -> str:
        return "deepinfra"

    def bind_tools(self, tools: Sequence, *, tool_choice: str = "auto", **kwargs: Any):
        schemas = [convert_to_openai_tool(tool) for tool in tools]
        choice = tool_choice if tool_choice in {"auto", "none", "required"} else {
            "type": "function", "function": {"name": tool_choice},
        }
        return self.bind(tools=schemas, tool_choice=choice, parallel_tool_calls=tool_choice == "auto", **kwargs)

    def _generate(self, messages, stop=None, run_manager=None, **kwargs):
        raise NotImplementedError("Use asynchronous DeepInfra inference")

    async def _agenerate(self, messages, stop=None, run_manager=None, **kwargs):
        return await agenerate_from_stream(self._astream(messages, stop=stop, **kwargs))

    async def ready(self) -> bool:
        # Discovery checks the exact model and key without issuing a generation.
        async with self.client.stream("GET", "models", timeout=4) as response:
            if response.status_code != 200:
                return False
            body = bytearray()
            async for chunk in response.aiter_bytes():
                body.extend(chunk)
                if len(body) > MAX_STREAM_BYTES:
                    return False
        return any(model.get("id") == self.model for model in json.loads(body)["data"])

    async def _astream(self, messages, stop=None, run_manager=None, **kwargs):
        limit = min(kwargs.pop("max_tokens", self.max_tokens), self.max_tokens)
        payload = {
            "model": self.model, "messages": [_message(message) for message in messages],
            "temperature": self.temperature, "max_tokens": limit, "stream": True,
            "stream_options": {"include_usage": True},
            "reasoning_effort": kwargs.pop("reasoning_effort", self.reasoning_effort),
        }
        payload.update({key: kwargs[key] for key in ("tools", "tool_choice", "parallel_tool_calls") if key in kwargs})
        if stop:
            payload["stop"] = stop
        pending_calls: dict[int, dict] = {}
        finish_reason = None
        usage_metadata = None
        cost = None
        try:
            async with self.client.stream("POST", "chat/completions", json=payload) as response:
                if response.status_code == 413:
                    raise ContextBudgetError("DeepInfra context budget exceeded")
                if response.status_code != 200 or "text/event-stream" not in response.headers.get("content-type", ""):
                    raise BedrockUnavailableError
                async for event in _events(response):
                    if event == "[DONE]":
                        if finish_reason not in {"stop", "length", "tool_calls"}:
                            raise ValueError("Incomplete completion")
                        if bool(pending_calls) != (finish_reason == "tool_calls"):
                            raise ValueError("Incomplete function calls")
                        calls = []
                        ids = set()
                        for index in sorted(pending_calls):
                            call = pending_calls[index]
                            if (not call["id"] or not call["name"] or call["id"] in ids
                                    or not isinstance(json.loads(call["args"]), dict)):
                                raise ValueError("Invalid function call")
                            ids.add(call["id"])
                            calls.append({**call, "index": index})
                        metadata = {"sapio_provider": "deepinfra", "stopReason": finish_reason}
                        if cost is not None:
                            metadata["provider_cost_usd"] = cost
                        yield ChatGenerationChunk(message=AIMessageChunk(
                            content="", tool_call_chunks=calls, response_metadata=metadata, usage_metadata=usage_metadata,
                        ))
                        return
                    frame = json.loads(event, parse_float=Decimal)
                    if frame.get("error"):
                        raise BedrockUnavailableError
                    if frame.get("usage") is not None:
                        usage_metadata, cost = _usage(frame["usage"])
                    for choice in frame.get("choices", []):
                        if choice.get("index", 0) != 0:
                            raise ValueError("Unexpected choice")
                        finish_reason = choice.get("finish_reason") or finish_reason
                        delta = choice.get("delta") or {}
                        # reasoning_content is never added to messages, logs or frontend deltas.
                        content = delta.get("content") or ""
                        for call in delta.get("tool_calls") or []:
                            function = call.get("function") or {}
                            index = call["index"]
                            if type(index) is not int or not 0 <= index < 20:
                                raise ValueError("Invalid function call index")
                            pending = pending_calls.setdefault(index, {"id": "", "name": "", "args": ""})
                            for field, part in (("id", call.get("id")), ("name", function.get("name")),
                                                ("args", function.get("arguments"))):
                                if part is not None:
                                    if not isinstance(part, str):
                                        raise ValueError("Invalid function delta")
                                    pending[field] += part
                        if content:
                            yield ChatGenerationChunk(message=AIMessageChunk(content=content))
            raise BedrockUnavailableError
        except httpx.TimeoutException:
            raise GenerationTimeoutError from None
        except (httpx.HTTPError, ValueError, TypeError, KeyError, AttributeError):
            raise BedrockUnavailableError from None
