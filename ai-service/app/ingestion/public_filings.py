"""Index the latest public SEC HTML filings as the shared demo corpus.

SEC EDGAR content is public information that may be copied and reused. This
command still requires --authorized. --estimate downloads and chunks only; it
does not call DeepInfra or write the index. Identical batches are no-ops.
Does not delete an existing Ollama or DeepInfra index. Does not run on the chat path.
"""
from __future__ import annotations

import argparse
import asyncio
import json
from datetime import UTC, datetime
from itertools import batched
from pathlib import Path

import httpx

from app.clients.rag_storage import RagStorageClient
from app.core.config import settings
from app.ingestion.models import Config, Origin
from app.ingestion.parsers import IngestionError
from app.ingestion.public_index import _get, preferred_html_filing
from app.ingestion.service import Ingestor, digest
from app.services.context_service import ContextService, TOKENIZER_REPO, TOKENIZER_REVISION
from app.services.embedding_service import EmbeddingService

TICKERS = "https://www.sec.gov/files/company_tickers.json"
FORMS = {"10-K", "10-Q", "8-K", "20-F", "DEF 14A", "10-K/A", "10-Q/A", "8-K/A", "20-F/A"}
DEMO_SYMBOLS = (
    "AAPL", "MSFT", "NVDA", "GOOGL", "AMZN", "META",
    "JPM", "V", "MA",
    "NKE", "KO", "MCD",
    "TSLA", "BA",
    "JNJ", "PFE",
)
SEC_CONFIG = Config(max_bytes=32_000_000, max_characters=10_000_000, max_blocks=100_000)
RIGHTS = (
    "SEC EDGAR filings are public information and may be copied or further distributed "
    "without SEC permission. Confirm storage, reuse and DeepInfra processing before indexing."
)


def ticker_map(client: httpx.Client) -> dict[str, dict[str, str]]:
    payload = _get(client, TICKERS).json()
    mapping = {}
    for row in payload.values():
        ticker = str(row.get("ticker") or "").upper()
        cik = str(row.get("cik_str") or "").strip()
        if ticker and cik.isdigit():
            mapping[ticker] = {"cik": cik, "company": str(row.get("title") or ticker)}
    return mapping


def origin_for(symbol: str, meta: dict, form: str) -> Origin:
    period = meta.get("period")
    year = int(period[:4]) if period else None
    return Origin(
        format="html",
        title=f"{symbol} {form}",
        source_id="sec-edgar",
        original_url=meta["url"],
        publisher=meta["company"],
        company=meta["company"],
        ticker=symbol,
        cik=str(int(meta["cik"])),
        accession=meta["accession"].replace("-", ""),
        filing_form=form,
        fiscal_year=year,
        fiscal_period=period,
        publication_date=datetime.strptime(meta["filed"], "%Y-%m-%d").date(),
        retrieved_at=datetime.now(UTC),
        language="en",
    )


def load_filing(client: httpx.Client, cache: Path, meta: dict) -> bytes:
    path = cache / f"{meta['accession'].replace('-', '')}-{meta['document']}"
    if path.exists():
        return path.read_bytes()
    raw = _get(client, meta["url"]).content
    path.write_bytes(raw)
    return raw


def ingest_symbol(ingestor: Ingestor, client: httpx.Client, cache: Path, symbol: str, cik: str, form: str):
    meta, raw = preferred_html_filing(
        client, cik, form, lambda filing: load_filing(client, cache, filing))
    result = ingestor.external(raw, origin_for(symbol, meta, meta.get("form") or form), processing_authorized=True)
    tokens = sum(chunk.token_count for chunk in result.chunks)
    return meta, raw, result, tokens


async def index_public(result, embedder: EmbeddingService, storage: RagStorageClient):
    for batch in batched(result.chunks, 12):
        embeddings = await embedder.embed_documents(batch)
        await storage.index(result.document, list(zip(batch, embeddings, strict=True)),
                            owner_id=None, storage_authorized=True)
    await storage.activate(result.document, embedder.identity, owner_id=None,
                           expected_chunk_count=len(result.chunks))


def state_path(cache: Path) -> Path:
    return cache / "public-filings-state.json"


def load_state(cache: Path) -> dict:
    path = state_path(cache)
    if not path.exists():
        return {}
    return json.loads(path.read_text())


def save_state(cache: Path, state: dict) -> None:
    state_path(cache).write_text(json.dumps(state, indent=2, sort_keys=True))


def identity_key(embedder: EmbeddingService | None) -> str:
    if embedder is None:
        return "estimate"
    identity = embedder.identity
    return "|".join((identity.provider, identity.model, identity.model_revision, identity.preprocessing_version))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--authorized", action="store_true", required=True)
    parser.add_argument("--estimate", action="store_true",
                        help="Download and chunk only. Do not embed or write the index.")
    parser.add_argument("--symbol", action="append")
    parser.add_argument("--form", default="10-K")
    parser.add_argument("--cache", type=Path, default=Path("/tmp/sapio-sec-filings"))
    parser.add_argument("--force", action="store_true", help="Reindex even when the local state is unchanged.")
    args = parser.parse_args()
    if args.form not in FORMS:
        parser.error("This indexer accepts HTML 10-K, 10-Q, 8-K, 20-F and DEF 14A filings.")
    symbols = tuple(symbol.upper() for symbol in (args.symbol or DEMO_SYMBOLS))
    args.cache.mkdir(parents=True, exist_ok=True)
    tokenizer = ContextService(settings).tokenizer
    ingestor = Ingestor(lambda text: len(tokenizer.encode(text, add_special_tokens=False).ids),
                        f"{TOKENIZER_REPO}@{TOKENIZER_REVISION}", SEC_CONFIG)
    print(json.dumps({"rights": RIGHTS, "form": args.form, "symbols": list(symbols),
                      "estimate": args.estimate}))

    async def run():
        storage = None if args.estimate else RagStorageClient.from_settings(settings)
        embedder = None if args.estimate else EmbeddingService.from_settings(settings)
        state = load_state(args.cache)
        totals = {"documents": 0, "chunks": 0, "tokens": 0, "bytes": 0, "skipped": 0, "failed": 0}
        try:
            with httpx.Client(timeout=60.0, follow_redirects=False, trust_env=False) as client:
                issuers = ticker_map(client)
                for symbol in symbols:
                    issuer = issuers.get(symbol)
                    if issuer is None:
                        totals["failed"] += 1
                        print(json.dumps({"symbol": symbol, "error": "unknown_ticker"}))
                        continue
                    try:
                        meta, raw, result, tokens = ingest_symbol(
                            ingestor, client, args.cache, symbol, issuer["cik"], args.form)
                    except (SystemExit, IngestionError, httpx.HTTPError, ValueError) as exc:
                        totals["failed"] += 1
                        print(json.dumps({"symbol": symbol, "error": type(exc).__name__}))
                        continue
                    key = f"{symbol}:{args.form}"
                    previous = state.get(key) or {}
                    unchanged = (not args.force and previous.get("accession") == meta["accession"]
                                 and previous.get("version") == result.document.version
                                 and previous.get("identity") == identity_key(embedder)
                                 and not args.estimate)
                    row = {
                        "symbol": symbol, "cik": meta["cik"], "company": meta["company"],
                        "form": meta.get("form") or args.form, "accession": meta["accession"], "filed": meta["filed"],
                        "period": meta["period"], "url": meta["url"], "chunks": len(result.chunks),
                        "tokens": tokens, "bytes": len(raw), "content_hash": digest(raw),
                        "status": "unchanged" if unchanged else result.status,
                    }
                    print(json.dumps(row))
                    totals["documents"] += 1
                    totals["chunks"] += len(result.chunks)
                    totals["tokens"] += tokens
                    totals["bytes"] += len(raw)
                    if args.estimate or unchanged:
                        totals["skipped"] += int(unchanged)
                        continue
                    await index_public(result, embedder, storage)
                    state[key] = {"accession": meta["accession"], "version": result.document.version,
                                  "identity": identity_key(embedder), "chunks": len(result.chunks)}
                    save_state(args.cache, state)
        finally:
            if embedder is not None:
                await embedder.aclose()
            if storage is not None:
                await storage.aclose()
        storage_bytes = totals["chunks"] * (1024 * 4 + 2048)
        print(json.dumps({
            **totals,
            "embedding_tokens": totals["tokens"],
            "estimated_vector_and_text_bytes": storage_bytes,
            "deepinfra_embedding_usd_per_million_tokens": 0.01,
            "estimated_embedding_usd": round(totals["tokens"] / 1_000_000 * 0.01, 4),
        }))

    asyncio.run(run())


if __name__ == "__main__":
    main()
