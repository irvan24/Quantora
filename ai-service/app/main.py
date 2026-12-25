from contextlib import asynccontextmanager

import asyncio
import os

import httpx

from botocore.exceptions import BotoCoreError, ClientError

from fastapi import FastAPI, Request, status
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse

from app.clients.rag_storage import RagStorageClient
from app.clients.financial_client import financial_client
from app.core.config import settings
from app.routers.chat import chat_service, router as chat_router
from app.tools.web_search import parallel_provider
from app.services.trusted_sources import trusted_sources
from app.workflows.deep_research.api import research_lifespan, router as research_router


@asynccontextmanager
async def lifespan(_app: FastAPI):
    trusted_sources()
    inference = chat_service.llm if settings.llm_provider == "deepinfra" else None
    storage = None
    try:
        await financial_client.open()
        if settings.sapio_document_search_enabled:
            storage = RagStorageClient.from_settings(settings)
            chat_service.tools.document_storage = storage
            reranker = chat_service.tools.document_reranker
            if reranker is not None and "PYTEST_CURRENT_TEST" not in os.environ:
                try:
                    await reranker.warmup()
                except Exception:
                    pass
        async with parallel_provider.lifespan(), research_lifespan(_app):
            yield
    finally:
        if storage:
            chat_service.tools.document_storage = None
            await storage.aclose()
        embedder = chat_service.tools.document_embedder
        if embedder is not None:
            await embedder.aclose()
        reranker = chat_service.tools.document_reranker
        closer = getattr(reranker, "aclose", None)
        if closer is not None:
            await closer()
        await financial_client.close()
        if inference is not None:
            await inference.client.aclose()
            chat_service.__dict__.pop("llm", None)
            chat_service.__dict__.pop("chain", None)


app = FastAPI(title="Sapio AI service", description="API for Sapio AI service", lifespan=lifespan)


@app.exception_handler(RequestValidationError)
async def validation_error(_request: Request, exc: RequestValidationError):
    return JSONResponse(
        status_code=status.HTTP_422_UNPROCESSABLE_CONTENT,
        content={
            "detail": [
                {key: error[key] for key in ("loc", "type", "msg")}
                for error in exc.errors()
            ]
        },
    )


@app.get("/health", status_code=200)
def health_check():
    return {"status": "healthy"}

@app.get("/ready", responses={503: {"description": "Configured inference provider is unavailable"}})
async def readiness_check():
    if settings.llm_provider == "deepinfra":
        try:
            if await chat_service.llm.ready():
                return {"status": "ready", "provider": "deepinfra", "model": "available"}
        except (ValueError, KeyError, TypeError, AttributeError, httpx.HTTPError):
            pass
        return JSONResponse({"status": "deepinfra_unavailable"}, status_code=503)

    def model_status():
        model = chat_service.llm
        control = model.bedrock_client
        if ":foundation-model/" in model.model_id or model.model_id.startswith(("amazon.", "anthropic.", "openai.")):
            control.get_foundation_model(modelIdentifier=model.model_id)
            return True
        profile = control.get_inference_profile(inferenceProfileIdentifier=model.model_id)
        return profile["status"] == "ACTIVE"

    try:
        if await asyncio.wait_for(asyncio.to_thread(model_status), 2):
            return {"status": "ready", "bedrock": "available", "model": "available"}
        state = "model_unavailable"
    except ClientError as error:
        state = ("model_unavailable" if error.response.get("Error", {}).get("Code") == "ResourceNotFoundException"
                 else "bedrock_unavailable")
    except (TimeoutError, BotoCoreError, ValueError):
        state = "bedrock_unavailable"
    return JSONResponse({"status": state}, status_code=503)


app.include_router(chat_router)

app.include_router(research_router)
