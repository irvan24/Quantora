import logging

from fastapi import APIRouter, HTTPException, status

from app.schemas.chat import ChatRequest, ChatResponse
from app.services.chat_service import ChatService, GenerationTimeoutError, OllamaUnavailableError

logger = logging.getLogger(__name__)
router = APIRouter(tags=["Chat"])
chat_service = ChatService()


@router.post("/chat", response_model=ChatResponse)
async def chat(request: ChatRequest):
    try:
        response = await chat_service.generate_response(request.messages)
    except OllamaUnavailableError:
        logger.warning("Ollama is unreachable")
        raise HTTPException(status.HTTP_503_SERVICE_UNAVAILABLE, "Ollama is unavailable") from None
    except GenerationTimeoutError:
        logger.warning("Chat generation timed out")
        raise HTTPException(status.HTTP_504_GATEWAY_TIMEOUT, "Chat generation timed out") from None
    except Exception:
        logger.error("Unexpected chat generation failure")
        raise HTTPException(status.HTTP_500_INTERNAL_SERVER_ERROR, "Chat generation failed") from None

    return ChatResponse(response=response)
