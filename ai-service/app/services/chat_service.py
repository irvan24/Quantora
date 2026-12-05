import asyncio

import httpx
from langchain_ollama import ChatOllama
from langchain_core.prompts import ChatPromptTemplate, MessagesPlaceholder
from langchain_core.output_parsers import StrOutputParser

from app.core.config import settings
from app.prompts.chats import SYSTEM_PROMPT
from app.schemas.chat import ChatMessage


class OllamaUnavailableError(Exception):
    pass


class GenerationTimeoutError(Exception):
    pass


class ChatService:

    def __init__(self):
        self.timeout_seconds = settings.llm_timeout_seconds
        self.llm = ChatOllama(
            model=settings.llm_model,
            temperature=settings.llm_temperature,
            base_url=settings.ollama_base_url,
        )
        # Initialiser le prompt
        self.prompt = ChatPromptTemplate.from_messages([
            ("system", SYSTEM_PROMPT),
            MessagesPlaceholder("history"),
        ])
        # Construire la chain
        self.chain = self.prompt | self.llm | StrOutputParser()

    async def generate_response(self, messages: list[ChatMessage]) -> str:
        formatted_messages = []
        for message in messages:
            if message.role == "user":
                formatted_messages.append(("human", message.content))
            else:
                formatted_messages.append(("ai", message.content))

        try:
            async with asyncio.timeout(self.timeout_seconds):
                return await self.chain.ainvoke({"history": formatted_messages})
        except (TimeoutError, httpx.TimeoutException):
            raise GenerationTimeoutError from None
        except (ConnectionError, httpx.NetworkError, httpx.ProxyError, httpx.RemoteProtocolError):
            raise OllamaUnavailableError from None
