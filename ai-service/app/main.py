import httpx

from fastapi import FastAPI, Request, status
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse

from app.core.config import settings
from app.routers.chat import router as chat_router

app = FastAPI(title="Sapio AI service", description="API for Sapio AI service")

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
