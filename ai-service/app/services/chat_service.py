import asyncio
from collections.abc import AsyncGenerator, Iterator
from contextlib import aclosing, asynccontextmanager, contextmanager
from contextvars import ContextVar

import httpx
from langchain_ollama import ChatOllama
from langchain_core.prompts import ChatPromptTemplate, MessagesPlaceholder

from app.core.config import settings
from app.core.telemetry import GenerationMetrics
from app.prompts.chats import SYSTEM_PROMPT
from app.schemas.chat import ChatMessage


class OllamaUnavailableError(Exception):
    pass


class GenerationTimeoutError(Exception):
    pass


_stream_response: ContextVar[list[httpx.Response] | None] = ContextVar("ollama_stream_response", default=None)


async def _capture_response(response: httpx.Response):
    responses = _stream_response.get()
    if responses is not None:
        responses.append(response)


@asynccontextmanager
async def _close_upstream_on_exit():
    # LangChain may be suspended after a yield when the downstream queue is full.
    # Close its actual HTTP response even if nested iterators have yet to unwind.
    responses: list[httpx.Response] = []
    token = _stream_response.set(responses)
    try:
        yield
    finally:
        _stream_response.reset(token)
        for response in responses:
            await response.aclose()


class ChatService:

    def __init__(self):
        self.timeout_seconds = settings.llm_timeout_seconds
        self.stream_max_seconds = settings.llm_stream_max_seconds
        self.llm = ChatOllama(
            model=settings.llm_model,
            temperature=settings.llm_temperature,
            base_url=settings.ollama_base_url,
            num_ctx=settings.llm_context_window,
            num_predict=settings.llm_max_output_tokens,
            async_client_kwargs={"event_hooks": {"response": [_capture_response]}},
        )
        # Initialiser le prompt
        self.prompt = ChatPromptTemplate.from_messages([
            ("system", SYSTEM_PROMPT),
            MessagesPlaceholder("history"),
        ])
        self.chain = self.prompt | self.llm
        # Read provider metadata internally. Only message text is yielded to SSE.
        self.stream_chain = self.prompt | self.llm.bind(reasoning=False)

    @staticmethod
    def _format_history(messages: list[ChatMessage]) -> dict[str, list[tuple[str, str]]]:
        return {
            "history": [
                ("human" if message.role == "user" else "ai", message.content)
                for message in messages
            ]
        }

    @staticmethod
    @contextmanager
    def _translate_ollama_errors() -> Iterator[None]:
        try:
            yield
        except (TimeoutError, httpx.TimeoutException):
            raise GenerationTimeoutError from None
        except (ConnectionError, httpx.NetworkError, httpx.ProxyError, httpx.RemoteProtocolError):
            raise OllamaUnavailableError from None

    async def generate_response(self, messages: list[ChatMessage], metrics: GenerationMetrics) -> str:
        with self._translate_ollama_errors():
            async with asyncio.timeout(self.timeout_seconds):
                message = await self.chain.ainvoke(self._format_history(messages))
                metrics.provider(message.response_metadata)
                return message.text

    async def stream_response(self, messages: list[ChatMessage], metrics: GenerationMetrics) -> AsyncGenerator[str, None]:
        loop = asyncio.get_running_loop()
        started_at = loop.time()
        hard_deadline = started_at + self.stream_max_seconds
        idle_deadline = started_at + self.timeout_seconds
        with self._translate_ollama_errors():
            async with _close_upstream_on_exit(), aclosing(self.stream_chain.astream(self._format_history(messages))) as chunks:
                while True:
                    deadline = min(hard_deadline, idle_deadline)
                    if loop.time() >= deadline:
                        raise GenerationTimeoutError
                    async with asyncio.timeout_at(deadline):
                        chunk = await anext(chunks, None)
                    if chunk is None:
                        return
                    if chunk.response_metadata.get("done") is True:
                        metrics.provider(chunk.response_metadata)
                    if chunk.text:
                        metrics.first_text()
                        idle_deadline = loop.time() + self.timeout_seconds
                        yield chunk.text
