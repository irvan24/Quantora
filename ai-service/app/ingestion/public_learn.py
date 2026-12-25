"""Index published, approved Learn lessons for the main platform corpus.

Requires --authorized. Identical batches are no-ops. Drafts and fixtures are skipped.
Does not delete an existing Ollama or DeepInfra index. Does not run on the chat path.
"""
from __future__ import annotations

import argparse
import asyncio
import json
from itertools import batched
from pathlib import Path

from app.clients.rag_storage import RagStorageClient
from app.core.config import settings
from app.ingestion.models import Config
from app.ingestion.parsers import IngestionError
from app.ingestion.service import Ingestor
from app.services.context_service import ContextService, TOKENIZER_REPO, TOKENIZER_REVISION
from app.services.embedding_service import EmbeddingService

DEFAULT_ROOT = Path(__file__).resolve().parents[3] / "content-studio"


def published_lessons(root: Path) -> list[tuple[str, str, str]]:
    lessons = []
    courses = root / "courses"
    if not courses.is_dir():
        raise SystemExit(f"Learn corpus not found at {courses}")
    for metadata in sorted(courses.glob("*/*/*/metadata.json")):
        subject, module, slug = metadata.parts[-4:-1]
        lessons.append((subject, module, slug))
    return lessons


async def index_learn(root: Path, embedder: EmbeddingService, storage: RagStorageClient) -> dict[str, int]:
    tokenizer = ContextService(settings).tokenizer
    ingestor = Ingestor(lambda text: len(tokenizer.encode(text, add_special_tokens=False).ids),
                        f"{TOKENIZER_REPO}@{TOKENIZER_REVISION}", Config())
    indexed = skipped = 0
    for subject, module, slug in published_lessons(root):
        try:
            result = ingestor.lesson(root, subject, module, slug)
        except IngestionError:
            skipped += 1
            continue
        if not result.chunks:
            skipped += 1
            continue
        for batch in batched(result.chunks, 12):
            embeddings = await embedder.embed_documents(batch)
            await storage.index(result.document, list(zip(batch, embeddings, strict=True)),
                                owner_id=None, storage_authorized=True)
        await storage.activate(result.document, embedder.identity, owner_id=None,
                               expected_chunk_count=len(result.chunks))
        indexed += 1
        print(json.dumps({"subject": subject, "module": module, "lesson": slug,
                          "chunks": len(result.chunks), "status": result.status}))
    return {"indexed": indexed, "skipped": skipped}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--authorized", action="store_true", required=True)
    parser.add_argument("--root", type=Path, default=DEFAULT_ROOT)
    args = parser.parse_args()

    async def run():
        storage = RagStorageClient.from_settings(settings)
        embedder = EmbeddingService.from_settings(settings)
        try:
            summary = await index_learn(args.root, embedder, storage)
            print(json.dumps({**summary, "provider": embedder.identity.provider,
                              "model": embedder.identity.model,
                              "revision": embedder.identity.model_revision}))
        finally:
            await embedder.aclose()
            await storage.aclose()

    asyncio.run(run())


if __name__ == "__main__":
    main()
