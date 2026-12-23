"""Reproduce the frozen SEC corpus from locally authorized inputs."""

import argparse
import asyncio
from itertools import batched
import json
from pathlib import Path

from tokenizers import Tokenizer

from app.clients.rag_storage import RagStorageClient
from app.core.config import settings
from app.evaluations.rag import DATASET
from app.ingestion.models import Config, Origin, Result
from app.ingestion.service import Ingestor, digest, read_local
from app.services.embedding_service import EmbeddingService


MANIFEST = Path(__file__).with_name("rag_corpus_manifest.json")


def prepare(root: Path, tokenizer_path: Path) -> list[Result]:
    manifest = json.loads(MANIFEST.read_bytes())
    config = Config(target=manifest["chunks"]["target_tokens"], overlap=manifest["chunks"]["overlap_tokens"])
    raw = read_local(tokenizer_path.parent, tokenizer_path.name, 32_000_000)
    if digest(raw) != manifest["tokenizer_sha256"]:
        raise SystemExit("Local tokenizer does not match the corpus manifest.")
    tokenizer = Tokenizer.from_str(raw.decode())
    ingestor = Ingestor(lambda text: len(tokenizer.encode(text, add_special_tokens=False).ids),
                        "sha256:" + digest(raw), config)
    cases = json.loads(DATASET.read_bytes())["cases"]
    references = {(ref["document_version"], ref["chunk_id"]) for case in cases for ref in case["references"]}
    results = []
    for ticker, expected in manifest["corpus"].items():
        contents = read_local(root, expected["local_file"], config.max_bytes)
        if digest(contents) != expected["raw_sha256"]:
            raise SystemExit(f"{ticker} source bytes do not match the frozen representation.")
        origin = Origin.model_validate(expected["origin"])
        result = ingestor.external(contents, origin, processing_authorized=True)
        if result.document.version != expected["document_version"] or len(result.chunks) != expected["chunks"]:
            raise SystemExit(f"{ticker} chunks do not match the frozen corpus.")
        print(f"Verified {ticker}: {len(result.chunks)} chunks")
        results.append(result)
    actual = {(chunk.document_version, chunk.id) for result in results for chunk in result.chunks}
    if not references <= actual:
        raise SystemExit("Labeled passages do not match the reconstructed corpus.")
    return results


async def index(results: list[Result], owner: int):
    manifest = json.loads(MANIFEST.read_bytes())
    revision = manifest["qwen3-embedding:0.6b"]["digest"]
    if settings.embedding_model != "qwen3-embedding:0.6b" or settings.embedding_model_revision != revision:
        raise SystemExit("Configure the frozen embedding model and EMBEDDING_MODEL_REVISION before indexing.")
    storage = RagStorageClient.from_settings(settings)
    embedder = EmbeddingService.from_ollama(settings)
    try:
        for result in results:
            for batch in batched(result.chunks, 12):
                embeddings = await embedder.embed_documents(batch)
                await storage.index(result.document, list(zip(batch, embeddings, strict=True)),
                                    owner_id=owner, storage_authorized=True)
            await storage.activate(result.document, embedder.identity, owner_id=owner,
                                   expected_chunk_count=len(result.chunks))
            print(f"Activated {result.document.origin.ticker} for the isolated evaluation owner.")
    finally:
        await storage.aclose()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", required=True, type=Path, help="Local directory with the manifest's filing representations.")
    parser.add_argument("--tokenizer", required=True, type=Path, help="Path to the pinned tokenizer.json.")
    parser.add_argument("--authorized", required=True, action="store_true", help="Attest processing and storage rights.")
    parser.add_argument("--isolated-owner", type=int, help="Index into this isolated Spring account. Omit for read-only verification.")
    args = parser.parse_args()
    if args.isolated_owner is not None and args.isolated_owner <= 0:
        parser.error("--isolated-owner must be a positive account ID")
    results = prepare(args.root, args.tokenizer)
    if args.isolated_owner is not None:
        asyncio.run(index(results, args.isolated_owner))


if __name__ == "__main__":
    main()
