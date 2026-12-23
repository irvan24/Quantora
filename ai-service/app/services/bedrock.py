"""Bedrock-specific lifecycle and error handling for the conversational model."""

import asyncio
import logging
from contextlib import asynccontextmanager, contextmanager
from contextvars import ContextVar
from threading import Lock

from botocore.config import Config
from botocore.exceptions import BotoCoreError, ClientError, ConnectTimeoutError, ReadTimeoutError
from langchain_aws import ChatBedrockConverse
from langchain_core.exceptions import ContextOverflowError

from app.core.config import Settings
from app.services.context_service import ContextBudgetError

logger = logging.getLogger(__name__)


class BedrockUnavailableError(Exception):
    pass


class GenerationTimeoutError(Exception):
    pass


class _StreamScope:
    def __init__(self):
        self.body = None
        self.closed = False
        self.lock = Lock()

    def attach(self, body):
        with self.lock:
            if not self.closed:
                self.body = body
                return
        # The request finished opening after the downstream task was cancelled.
        body.close()

    def close(self):
        with self.lock:
            self.closed = True
            body, self.body = self.body, None
        if body is not None:
            body.close()


_active_stream: ContextVar[_StreamScope | None] = ContextVar("bedrock_stream", default=None)


def capture_stream(parsed, **_kwargs):
    scope = _active_stream.get()
    if scope is not None and (body := parsed.get("stream")) is not None:
        scope.attach(body)


@asynccontextmanager
async def close_upstream_on_exit():
    # LangChain runs boto3 in an executor. Closing the SDK event stream also
    # covers cancellation while the HTTP response is waiting for queue space.
    scope = _StreamScope()
    token = _active_stream.set(scope)
    try:
        yield
    finally:
        _active_stream.reset(token)
        try:
            await asyncio.wait_for(asyncio.to_thread(scope.close), timeout=2)
        except Exception as exc:
            logger.warning("Bedrock stream close failed (%s)", type(exc).__name__)


def create_model(settings: Settings) -> ChatBedrockConverse:
    model = ChatBedrockConverse(
        model=settings.llm_model,
        region_name=settings.bedrock_region,
        credentials_profile_name=settings.bedrock_aws_profile or None,
        max_tokens=settings.llm_max_output_tokens,
        temperature=settings.llm_temperature,
        config=Config(
            connect_timeout=min(5, settings.llm_timeout_seconds),
            read_timeout=settings.llm_timeout_seconds,
            retries={"mode": "standard", "total_max_attempts": 1},
        ),
    )
    model.client.meta.events.register("after-call.bedrock-runtime.ConverseStream", capture_stream)
    return model


@contextmanager
def translate_bedrock_errors():
    try:
        yield
    except (TimeoutError, ConnectTimeoutError, ReadTimeoutError):
        raise GenerationTimeoutError from None
    except ContextOverflowError:
        raise ContextBudgetError("The conversation exceeds the model context budget.") from None
    except ClientError as error:
        code = error.response.get("Error", {}).get("Code", "Unknown")
        logger.warning("Bedrock request failed (%s)", code)
        if code in {"ModelTimeoutException", "ModelTimeout"}:
            raise GenerationTimeoutError from None
        if code in {
            "AccessDeniedException", "ResourceNotFoundException", "ThrottlingException",
            "ServiceUnavailableException", "InternalServerException", "ModelNotReadyException", "ModelStreamErrorException",
            "ServiceQuotaExceededException", "ExpiredTokenException", "UnrecognizedClientException",
        }:
            raise BedrockUnavailableError from None
        raise RuntimeError("Bedrock generation failed") from None
    except (BotoCoreError, ConnectionError):
        raise BedrockUnavailableError from None
    except ValueError as error:
        # LangChain/Pydantic may wrap SDK credential resolution failures.
        cause = error.__cause__ or error.__context__
        if isinstance(cause, BotoCoreError):
            raise BedrockUnavailableError from None
        raise


class VisibleText:
    """Remove Nova inline thinking tags even when they straddle streamed chunks."""

    def __init__(self):
        self.pending = ""
        self.hidden = False

    def feed(self, text: str, *, final: bool = False) -> str:
        value = self.pending + text
        self.pending = ""
        visible = []
        while value:
            tag = "</thinking>" if self.hidden else "<thinking>"
            index = value.lower().find(tag)
            if index >= 0:
                if not self.hidden:
                    visible.append(value[:index])
                value = value[index + len(tag):]
                self.hidden = not self.hidden
                continue
            if not final:
                # Keep only a suffix that might finish the next delimiter.
                for size in range(min(len(tag) - 1, len(value)), 0, -1):
                    if tag.startswith(value[-size:].lower()):
                        self.pending, value = value[-size:], value[:-size]
                        break
            if not self.hidden:
                visible.append(value)
            break
        return "".join(visible)
