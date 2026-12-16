"""Serve Sapio for a benchmark using the existing local tokenizer file."""

import argparse
from pathlib import Path

import httpx
from fastapi.responses import Response
from app.routers.chat import _sse

import uvicorn
from tokenizers import Tokenizer

from app.main import app, chat_service


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--tokenizer", required=True)
    parser.add_argument("--port", type=int, default=18092)
    parser.add_argument("--sync-relay-file", type=Path,
                        help="Existing file switches inbound benchmark SSE requests to the real /chat endpoint.")
    args = parser.parse_args()
    if args.sync_relay_file:
        @app.middleware("http")
        async def route_sync_probe(request, call_next):
            if (request.method != "POST" or request.url.path != "/chat/stream"
                    or not args.sync_relay_file.exists()):
                return await call_next(request)
            safe_headers = {name: request.headers[name] for name in
                            ("content-type", "x-request-id", "x-document-grant", "x-financial-grant")
                            if name in request.headers}
            async with httpx.AsyncClient(transport=httpx.ASGITransport(app=app), base_url="http://benchmark") as client:
                result = await client.post("/chat", content=await request.body(), headers=safe_headers)
            if not result.is_success:
                return Response(status_code=result.status_code)
            answer = result.json()
            body = _sse("delta", {"text": answer["response"]})
            body += _sse("done", {"citations": answer["citations"]} if answer.get("citations") else {})
            return Response(body, media_type="text/event-stream")
    chat_service.context.tokenizer = Tokenizer.from_file(args.tokenizer)
    uvicorn.run(app, host="127.0.0.1", port=args.port)


if __name__ == "__main__":
    main()
