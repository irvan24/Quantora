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


def html_filing_candidates(client: httpx.Client, cik: str, form: str) -> list[dict]:
    padded = cik.zfill(10)
    payload = _get(client, SUBMISSIONS.format(cik=padded)).json()
    recent = payload["filings"]["recent"]
    wanted = {form}
    if form in {"10-K", "10-Q", "8-K", "20-F"}:
        wanted.add(form + "/A")
    candidates = []
    for i, name in enumerate(recent.get("form", [])):
        if name not in wanted:
            continue
        document = recent["primaryDocument"][i]
        if not document.lower().endswith((".htm", ".html")):
            continue
        accession = recent["accessionNumber"][i]
        candidates.append({
            "cik": padded,
            "company": payload.get("name"),
            "form": name,
            "accession": accession,
            "document": document,
            "url": f"{ARCHIVE}/{int(padded)}/{accession.replace('-', '')}/{document}",
            "filed": recent["filingDate"][i],
            "period": recent.get("reportDate", [""])[i] or None,
        })
    return candidates


def latest_html_filing(client: httpx.Client, cik: str, form: str) -> dict:
    candidates = html_filing_candidates(client, cik, form)
    if not candidates:
        raise SystemExit(f"No HTML {form} found for CIK {cik.zfill(10)}")
    return candidates[0]


def filing_looks_complete(raw: bytes, form: str) -> bool:
    """Reject partial amendments that omit the annual or quarterly report body."""
    base = form[:-2] if form.endswith("/A") else form
    if base == "8-K":
        return True
    text = raw.decode("utf-8", "ignore").lower()
    if base == "10-Q":
        return "item 1" in text and ("financial statement" in text or "consolidated" in text)
    if base in {"10-K", "20-F"}:
        return "item 1a" in text and (
            "item 8" in text or "item 18" in text or "consolidated balance" in text)
    return True


def preferred_html_filing(client: httpx.Client, cik: str, form: str, load) -> tuple[dict, bytes]:
    candidates = html_filing_candidates(client, cik, form)
    if not candidates:
        raise SystemExit(f"No HTML {form} found for CIK {cik.zfill(10)}")
    newest = candidates[0]
    raw = load(newest)
    if not newest["form"].endswith("/A") or filing_looks_complete(raw, newest["form"]):
        return newest, raw
    original = next((candidate for candidate in candidates if candidate["form"] == form), None)
    if original is None:
        return newest, raw
    return original, load(original)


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
    if args.form not in {"10-K", "10-Q", "8-K", "20-F", "DEF 14A", "10-K/A", "10-Q/A", "8-K/A", "20-F/A"}:
        parser.error("This indexer accepts HTML 10-K, 10-Q, 8-K, 20-F and DEF 14A filings.")
    args.cache.mkdir(parents=True, exist_ok=True)
    tokenizer = ContextService(settings).tokenizer
    ingestor = Ingestor(lambda text: len(tokenizer.encode(text, add_special_tokens=False).ids),
                        f"{TOKENIZER_REPO}@{TOKENIZER_REVISION}", Config(max_bytes=16_000_000))

    async def run():
        storage = RagStorageClient.from_settings(settings)
        if (settings.embedding_provider == "deepinfra"
                and not settings.sapio_external_document_processing):
            raise SystemExit("DeepInfra indexing of owner-scoped filings requires SAPIO_EXTERNAL_DOCUMENT_PROCESSING=true")
        embedder = EmbeddingService.from_settings(settings)
        try:
            with httpx.Client(timeout=30.0, follow_redirects=False, trust_env=False) as client:
                for symbol, cik in zip(args.symbol, args.cik, strict=True):
                    def load(filing, cache_dir=args.cache):
                        cache = cache_dir / f"{filing['accession'].replace('-', '')}-{filing['document']}"
                        if cache.exists():
                            return cache.read_bytes()
                        raw = _get(client, filing["url"]).content
                        cache.write_bytes(raw)
                        return raw

                    meta, raw = preferred_html_filing(client, cik, args.form, load)
                    cache = args.cache / f"{meta['accession'].replace('-', '')}-{meta['document']}"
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
                        filing_form=meta.get("form") or args.form,
                        fiscal_year=year,
                        fiscal_period=meta["period"],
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
            await embedder.aclose()
            await storage.aclose()

    asyncio.run(run())


if __name__ == "__main__":
    main()
