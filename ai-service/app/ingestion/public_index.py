"""Index a small set of public SEC HTML filings whose storage is authorized.

Requires an explicit --authorized attestation. Identical batches are no-ops in Spring.
Does not index Parallel or FMP payloads. Does not run on the chat path.
"""
from __future__ import annotations

import argparse
import asyncio
import json
import os
import time
from datetime import UTC, datetime
from itertools import batched
from pathlib import Path

import httpx

from app.clients.rag_storage import RagStorageClient
from app.core.config import settings
from app.ingestion.models import Config, Origin
from app.ingestion.service import Ingestor, digest
from app.services.context_service import ContextService, TOKENIZER_REPO, TOKENIZER_REVISION
from app.services.embedding_service import EmbeddingService

ARCHIVE = "https://www.sec.gov/Archives/edgar/data"
SUBMISSIONS = "https://data.sec.gov/submissions/CIK{cik}.json"


def _agent() -> str:
    agent = os.environ.get("SEC_CATALOG_USER_AGENT", "").strip()
    if not agent or "@" not in agent:
        raise SystemExit("SEC_CATALOG_USER_AGENT must include an organization and contact email.")
    return agent


def _get(client: httpx.Client, url: str) -> httpx.Response:
    time.sleep(0.35)
    response = client.get(url, headers={"User-Agent": _agent(), "Accept": "*/*"})
    if response.status_code in {403, 429}:
        raise SystemExit(f"SEC refused {url} (HTTP {response.status_code})")
    response.raise_for_status()
    return response


def latest_html_filing(client: httpx.Client, cik: str, form: str) -> dict:
    padded = cik.zfill(10)
    payload = _get(client, SUBMISSIONS.format(cik=padded)).json()
    recent = payload["filings"]["recent"]
    for i, name in enumerate(recent.get("form", [])):
        if name != form:
            continue
        document = recent["primaryDocument"][i]
        if not document.lower().endswith((".htm", ".html")):
            continue
        accession = recent["accessionNumber"][i]
        url = f"{ARCHIVE}/{int(padded)}/{accession.replace('-', '')}/{document}"
        return {
            "cik": padded,
            "company": payload.get("name"),
            "accession": accession,
            "document": document,
            "url": url,
            "filed": recent["filingDate"][i],
            "period": recent.get("reportDate", [""])[i] or None,
        }
    raise SystemExit(f"No HTML {form} found for CIK {padded}")


async def index_filing(result, owner: int, embedder: EmbeddingService, storage: RagStorageClient):
    for batch in batched(result.chunks, 12):
        embeddings = await embedder.embed_documents(batch)
        await storage.index(result.document, list(zip(batch, embeddings, strict=True)),
                            owner_id=owner, storage_authorized=True)
    await storage.activate(result.document, embedder.identity, owner_id=owner,
                           expected_chunk_count=len(result.chunks))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--authorized", action="store_true", required=True)
    parser.add_argument("--owner-id", type=int, required=True)
    parser.add_argument("--symbol", action="append", required=True)
    parser.add_argument("--cik", action="append", required=True)
    parser.add_argument("--form", default="10-K")
    parser.add_argument("--cache", type=Path, default=Path("/tmp/sapio-sec-filings"))
    args = parser.parse_args()
    if args.owner_id <= 0 or len(args.symbol) != len(args.cik):
        parser.error("Each --symbol needs a matching --cik, and --owner-id must be positive.")
    if args.form not in {"10-K", "10-Q"}:
        parser.error("Only 10-K and 10-Q HTML filings are eligible for this indexer.")
    args.cache.mkdir(parents=True, exist_ok=True)
    tokenizer = ContextService(settings).tokenizer
    ingestor = Ingestor(lambda text: len(tokenizer.encode(text, add_special_tokens=False).ids),
                        f"{TOKENIZER_REPO}@{TOKENIZER_REVISION}", Config(max_bytes=16_000_000))

    async def run():
        storage = RagStorageClient.from_settings(settings)
        embedder = EmbeddingService.from_ollama(settings)
        try:
            with httpx.Client(timeout=30.0, follow_redirects=False, trust_env=False) as client:
                for symbol, cik in zip(args.symbol, args.cik, strict=True):
                    meta = latest_html_filing(client, cik, args.form)
                    cache = args.cache / f"{meta['accession'].replace('-', '')}-{meta['document']}"
                    if cache.exists():
                        raw = cache.read_bytes()
                    else:
                        raw = _get(client, meta["url"]).content
                        cache.write_bytes(raw)
                    year = int(meta["period"][:4]) if meta["period"] else None
                    origin = Origin(
                        format="html",
                        title=f"{symbol} {args.form}",
                        source_id="sec-edgar",
                        original_url=meta["url"],
                        publisher=meta["company"],
                        company=meta["company"],
                        ticker=symbol,
                        cik=str(int(cik)),
                        accession=meta["accession"].replace("-", ""),
                        filing_form=args.form,
                        fiscal_year=year,
                        publication_date=datetime.strptime(meta["filed"], "%Y-%m-%d").date(),
                        retrieved_at=datetime.now(UTC),
                        language="en",
                    )
                    result = ingestor.external(raw, origin, processing_authorized=True)
                    await index_filing(result, args.owner_id, embedder, storage)
                    print(json.dumps({
                        "symbol": symbol, "url": meta["url"], "chunks": len(result.chunks),
                        "content_hash": digest(raw), "cached": cache.exists(),
                    }))
        finally:
            await storage.aclose()

    asyncio.run(run())


if __name__ == "__main__":
    main()
