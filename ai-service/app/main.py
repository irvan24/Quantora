from fastapi import FastAPI, Request, status
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse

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

app.include_router(chat_router)
