from contextlib import asynccontextmanager

import httpx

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
    await financial_client.open()
    storage = None
    try:
        if settings.sapio_document_search_enabled:
            storage = RagStorageClient.from_settings(settings)
            chat_service.tools.document_storage = storage
        async with parallel_provider.lifespan(), research_lifespan(_app):
            yield
    finally:
        if storage:
            chat_service.tools.document_storage = None
            await storage.aclose()
        await financial_client.close()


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

@app.get("/ready", responses={503: {"description": "Ollama or configured model is unavailable"}})
async def readiness_check():
    try:
        async with httpx.AsyncClient(base_url=settings.ollama_base_url, timeout=2.0) as client:
            response = await client.post("api/show", json={"model": settings.llm_model})
            if response.status_code == 404:
                state = "model_unavailable"
            else:
                response.raise_for_status()
                return {"status": "ready", "ollama": "available", "model": "available"}
    except (httpx.HTTPError, httpx.InvalidURL):
        state = "ollama_unavailable"
    return JSONResponse({"status": state}, status_code=503)


app.include_router(chat_router)

app.include_router(research_router)
