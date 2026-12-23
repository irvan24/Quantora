"""Run from ai-service with python -m experiments.retrieval_eval.

Optional --judgments JSON is a list of ten objects with "query" and
"relevant_document_ids" or "relevant_chunk_ids". Use the same label type
throughout. Without an explicit file, the default Learn labels require approved,
active lessons. Document scores use the first retrieved chunk per document.
"""

import argparse
import asyncio
import json
from math import ceil
from pathlib import Path
from resource import RUSAGE_SELF, getrusage
from statistics import mean, median
from time import perf_counter
import sys

from app.clients.rag_storage import RagStorageClient
from app.core.config import settings
from app.ingestion.service import fingerprint
from app.services.embedding_service import EmbeddingService
from app.services.reranking import CANDIDATE_K, RESULT_K, QwenReranker, RerankedRetriever
from app.services.retrieval import HybridRetriever, Retriever, SemanticRetriever


# Each ID identifies the lesson that directly answers the question.
LEARN_LABELS = (
    ("Why does leaving interest in the account increase the amount earned in year two?", "foundations-003"),
    ("How can my savings balance rise while it buys fewer groceries?", "foundations-004"),
    ("Why can owning shares in two companies from the same industry leave me exposed to one shock?", "foundations-010"),
    ("Does buying a fixed-rate bond below face value change the cash coupon I receive?", "foundations-006"),
    ("How does borrowing cash affect assets, liabilities, and book equity immediately?", "financial-analysis-018"),
    ("Can a company recognize a sale as revenue before its customer pays?", "financial-analysis-017"),
    ("Where does repayment of loan principal appear in the cash flow statement?", "financial-analysis-019"),
    ("What happens to perpetual-growth terminal value when the discount rate approaches the growth rate?", "valuation-035"),
    ("Why can borrowing and keeping the proceeds as excess cash leave enterprise value unchanged?", "valuation-026"),
    ("Why is the price-to-earnings multiple undefined when earnings per share are zero?", "valuation-029"),
)


def peak_rss_mib() -> float:
    peak = getrusage(RUSAGE_SELF).ru_maxrss
    return peak / (1024 ** 2 if sys.platform == "darwin" else 1024)


async def evaluate(retriever: Retriever, judgments, *, owner_id: int | None, depth: int,
                   chunk_labels: bool = False) -> None:
    options = {"owner_id": owner_id, "top_k": depth}
    before_rss = peak_rss_mib()
    reranked = isinstance(retriever, RerankedRetriever)
    if reranked:
        warmup = await retriever.rank_candidates(judgments[0][0], owner_id=owner_id)
        if warmup.fallback_reason:
            print(f"Warmup fallback: {warmup.fallback_reason}")
    else:
        await retriever.retrieve(judgments[0][0], **options)

    def ranks(hits):
        return list(dict.fromkeys(hit.chunk_id if chunk_labels else hit.provenance.document_id for hit in hits))

    rows = []
    for query, relevant in judgments:
        start = perf_counter()
        if reranked:
            result = await retriever.rank_candidates(query, owner_id=owner_id)
            returned, ranked_hits, candidates = result.ranked[:RESULT_K], result.ranked, result.candidates
            fallback = result.fallback_reason
        else:
            returned = ranked_hits = await retriever.retrieve(query, **options)
            candidates, fallback = ranked_hits[:CANDIDATE_K], None
        elapsed_ms = (perf_counter() - start) * 1000
        ranked = ranks(ranked_hits)
        top_five = len(set(ranks(returned)[:5]) & relevant)
        candidate_recall = len(set(ranks(candidates)) & relevant) / len(relevant)
        first = next((rank for rank, item in enumerate(ranked, 1) if item in relevant), None)
        rows.append((top_five / 5, top_five / len(relevant), candidate_recall,
                     first, elapsed_ms, len(ranked), fallback))

    if not any(row[5] for row in rows):
        raise SystemExit("All ten queries returned zero hits. Check the active corpus, owner scope and embedding identity.")

    def mrr(cutoff):
        return mean(1 / row[3] if row[3] and row[3] <= cutoff else 0 for row in rows)

    latencies = sorted(row[4] for row in rows)
    comparable_at_20 = reranked or depth >= 20
    candidate_metric = f"{mean(row[2] for row in rows):.3f}" if comparable_at_20 else "N/A"
    mrr_at_20 = f"{mrr(20):.3f}" if comparable_at_20 else "N/A"
    mrr_at_32 = ("N/A (20 reranked candidates)" if reranked else
                 f"{mrr(32):.3f}" if depth >= 32 else "N/A")
    print(f"Precision@5 {mean(row[0] for row in rows):.3f} | Recall@5 {mean(row[1] for row in rows):.3f}"
          f" | candidate Recall@20 {candidate_metric}")
    print(f"MRR@20 {mrr_at_20} | MRR@32 {mrr_at_32}")
    print(f"Latency (end to end) p50 {median(latencies):.1f} ms"
          f" | p95 {latencies[ceil(.95 * len(latencies)) - 1]:.1f} ms")
    peak_rss = peak_rss_mib()
    print(f"Python process peak RSS {peak_rss:.1f} MiB (increase during evaluation {peak_rss - before_rss:.1f} MiB)")
    unit = "chunk" if chunk_labels else "document"
    print(f"No labeled {unit} retrieved {sum(row[3] is None for row in rows)}/{len(rows)}"
          f" | first labeled {unit} below rank 5 {sum((row[3] or 0) > 5 for row in rows)}/{len(rows)}")
    if reranked:
        print(f"Reranker fallbacks {sum(row[6] is not None for row in rows)}/{len(rows)}")
    for (query, _), (_, recall, candidate_recall, first, elapsed_ms, count, fallback) in zip(
        judgments, rows, strict=True
    ):
        detail = f" fallback={fallback}" if fallback else ""
        print(f"rank={first or '-'} recall@5={recall:.2f} candidate_recall@20={candidate_recall:.2f}"
              f" {unit}s_ranked={count} {elapsed_ms:.1f} ms{detail} | {query}")


async def run(args) -> None:
    chunk_labels = False
    if args.judgments:
        cases = json.loads(args.judgments.read_text(encoding="utf-8"))
        chunk_labels = bool(cases) and "relevant_chunk_ids" in cases[0]
        field = "relevant_chunk_ids" if chunk_labels else "relevant_document_ids"
        if any(field not in case for case in cases):
            raise SystemExit("Use the same relevance label type for all ten queries.")
        judgments = [(case["query"], set(case[field])) for case in cases]
    else:
        judgments = [(query, {fingerprint(["sapios-learn", lesson])}) for query, lesson in LEARN_LABELS]
    if len(judgments) != 10 or len({query for query, _ in judgments}) != 10 or any(
        not query.strip() or not relevant for query, relevant in judgments
    ):
        raise SystemExit("Provide ten distinct queries with at least one relevant ID each.")

    client = RagStorageClient.from_settings(settings)
    try:
        embedder = EmbeddingService.from_ollama(settings)
        modes = ("semantic", "hybrid") if args.mode == "both" else (args.mode,)
        for mode in modes:
            retriever: Retriever = SemanticRetriever(embedder, client)
            if mode != "semantic":
                retriever = HybridRetriever(embedder, client)
            if mode == "reranked":
                retriever = RerankedRetriever(retriever, QwenReranker(settings))
            print(f"{mode.capitalize()} retrieval")
            await evaluate(retriever, judgments, owner_id=args.owner_id, depth=args.depth, chunk_labels=chunk_labels)
    finally:
        await client.aclose()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--mode", choices=("semantic", "hybrid", "both", "reranked"), default="semantic")
    parser.add_argument("--judgments", type=Path)
    parser.add_argument("--owner-id", type=int, help="Authorized private owner ID. Defaults to public Learn.")
    parser.add_argument("--depth", type=int, default=32, help="Chunk retrieval depth within the backend top-K limit.")
    args = parser.parse_args()
    if not 5 <= args.depth <= 100 or (args.owner_id is not None and args.owner_id < 1):
        parser.error("Use a depth of 5–100 and a positive owner ID when provided.")
    asyncio.run(run(args))
