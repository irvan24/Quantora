"""Local SEC RAG evaluation. Run with python -m app.evaluations.rag --help."""

import argparse
import asyncio
import hashlib
import json
import math
import platform
import sys
import re
from resource import RUSAGE_SELF, getrusage
from decimal import Decimal
from pathlib import Path
from statistics import mean, median
from time import perf_counter
from uuid import uuid4

import httpx

from app.clients.rag_storage import RagStorageClient
from app.core.config import settings
from app.evaluations.runner import save_report
from app.evaluations.scoring import parse_number
from app.services.embedding_service import EmbeddingService
from app.services.evidence_routing import route_evidence
from app.schemas.chat import ChatMessage
from app.services.reranking import CANDIDATE_K, QwenReranker, RerankedRetriever
from app.services.retrieval import HybridRetriever

DATASET = Path(__file__).parent / "datasets" / "rag_sec_v1.json"


# Numeric rubrics are independent of retrieved ranks and keyed to the frozen labels.
NUMERIC_RUBRICS = {
    "RAG-010": ("15", r"(?:US\$|USD|\$)\s*{{number}}\s*billion", "en"),
    "RAG-011": ("1.1", r"(?:US\$|USD|\$)\s*{{number}}\s*billion", "en"),
    "RAG-014": ("50115", r"(?:US\$|USD|\$)\s*{{number}}\s*million", "en"),
    "RAG-029": ("-3.9", r"{{number}}\s*(?:percentage points?|pp)\b", "en"),
    "RAG-047": ("0.3", r"{{number}}\s*(?:percentage points?|pp)\b", "en"),
    "RAG-067": ("25", r"{{number}}\s*%", "fr"),
}


def numeric_check(case_id, answer):
    rubric = NUMERIC_RUBRICS.get(case_id)
    if rubric is None:
        return None
    target, pattern, locale = rubric
    # Prefer the last value expressed in the required unit. Unsigned declines
    # and equivalent unit conversions are left for manual review.
    values = re.findall(pattern.replace("{{number}}", r"([+−-]?[0-9][0-9.,]*)"), answer, re.I)
    value = parse_number(values[-1], locale) if values else None
    if value is None or (Decimal(target) < 0 and value == -Decimal(target)):
        return "pending_manual_review"
    return "passed" if value == Decimal(target) else "failed"


def citation_shape(row):
    answer, citations = row.get("answer", ""), row.get("citations", [])
    pairs = re.findall(r"\[([1-9][0-9]?)\]\(#sapio-cite-([1-9][0-9]?)\)", answer)
    refs = list(dict.fromkeys(int(a) for a, _ in pairs))
    return (all(a == b for a, b in pairs) and refs == list(range(1, len(citations) + 1))
            and refs == [item.get("number") for item in citations]
            and re.search(r"\[E[1-9][0-9]?\]|\[\[cite:", answer, re.I) is None)

def ranks_score(ranked, relevant, candidates):
    first = next((i for i, identifier in enumerate(ranked, 1) if identifier in relevant), None)
    matched = [int(identifier in relevant) for identifier in ranked[:10]]
    ideal = sum(1 / math.log2(rank + 1) for rank in range(1, min(10, len(relevant)) + 1))
    return dict(p1=sum(matched[:1]), p5=sum(matched[:5]) / 5,
                r5=sum(matched[:5]) / len(relevant), r10=sum(matched) / len(relevant),
                candidate_recall=len(set(candidates) & relevant) / len(relevant),
                hit5=int(any(matched[:5])), mrr=1 / first if first else 0,
                ndcg10=sum(hit / math.log2(i + 2) for i, hit in enumerate(matched)) / ideal,
                p5_ceiling=min(len(relevant), 5) / 5, first_rank=first)


def latency(values):
    ordered = sorted(value for value in values if value is not None)
    if not ordered:
        return None
    return dict(p50=round(median(ordered), 2), p95=round(ordered[math.ceil(.95 * len(ordered)) - 1], 2),
                n=len(ordered))


async def retrieval(args, cases, report):
    if args.mode == "reranked" and settings.reranker_device == "mps":
        import torch
        if not torch.backends.mps.is_available():
            raise SystemExit("MPS unavailable; no CPU substitution.")
        torch.ones(1, device="mps").cpu()
    embedder = EmbeddingService.from_ollama(settings)
    client = RagStorageClient.from_settings(settings)
    hybrid = HybridRetriever(embedder, client)
    reranker = RerankedRetriever(hybrid, QwenReranker(settings)) if args.mode == "reranked" else None
    try:
        cases = [case for case in cases if case["references"]]
        for case in cases[:1]:
            started = perf_counter()
            await search(args, case, client, embedder, reranker)
            report["first_request_ms"] = round((perf_counter() - started) * 1000, 2)
        for case in cases:
            row = await search(args, case, client, embedder, reranker)
            report["rows"].append(row)
            save_report(report, args.output)
        for split in {"development", "held_out"}:
            rows = [row for row in report["rows"] if row["split"] == split]
            if rows:
                metrics = {key: round(mean(row[key] for row in rows), 4) for key in
                           ("p1","p5","r5","r10","candidate_recall","hit5","mrr","ndcg10","p5_ceiling")}
                report["summary"][split] = dict(n=len(rows), **metrics, fallbacks=sum(bool(r.get("fallback")) for r in rows),
                    total_ms=latency(row["latency_ms"] for row in rows),
                    embedding_ms=latency(row.get("embedding_ms") for row in rows),
                    backend_ms=latency(row.get("backend_ms") for row in rows))
    finally:
        await client.aclose()


async def search(args, case, client, embedder, reranker):
    query = case["question"]
    if args.contextualize:
        messages = [ChatMessage(**turn) for turn in [
            *case.get("history", []), {"role": "user", "content": query}
        ]]
        query = route_evidence(messages).query or query
    filters = {"ticker": args.ticker} if args.ticker else None
    # Preserve the held-out question text, including ambiguous standalone follow-ups.
    started = perf_counter()
    if reranker:
        run = await reranker.rank_candidates(query, owner_id=args.owner, filters=filters)
        hits, candidates, fallback = run.ranked, run.candidates, run.fallback_reason
        embedding_ms = backend_ms = None
    else:
        embedded = await embedder.embed_query(query)
        embedded_at = perf_counter()
        hits = await client.search(embedded, query=query if args.mode == "hybrid" else None,
                                   owner_id=args.owner, top_k=CANDIDATE_K, filters=filters)
        embedding_ms = (embedded_at - started) * 1000
        backend_ms = (perf_counter() - embedded_at) * 1000
        candidates, fallback = hits, None
    ranked = [hit.chunk_id for hit in hits]
    relevant = {ref["chunk_id"] for ref in case["references"]}
    return dict(id=case["id"], split=case["split"], category=case["category"], fallback=fallback,
                ranked=ranked, issuers=[h.provenance.document["origin"].get("ticker") for h in hits],
                latency_ms=round((perf_counter() - started) * 1000, 2),
                embedding_ms=embedding_ms, backend_ms=backend_ms,
                **ranks_score(ranked, relevant, [h.chunk_id for h in candidates]))


async def stream(client, url, token, question, conversation=None, history=()):
    if token:
        kwargs = dict(headers={"Authorization": "Bearer " + token},
                      json=dict(content=question, clientMessageId=str(uuid4()), conversationId=conversation))
    else:
        kwargs = dict(json={"messages": [*history, {"role":"user","content":question}]})
    started = perf_counter()
    fragments, citations, first, event, errors, assistant = [], [], None, "", [], None
    async with client.stream("POST", url, **kwargs) as response:
        response.raise_for_status()
        async for line in response.aiter_lines():
            if line.startswith("event: "):
                event = line[7:]
            elif line.startswith("data: "):
                data = json.loads(line[6:])
                if event == "accepted":
                    conversation = data["conversationId"]
                elif event == "delta":
                    if first is None:
                        first = (perf_counter() - started) * 1000
                    fragments.append(data["text"])
                elif event == "done":
                    citations = data.get("citations", [])
                    assistant = data.get("assistantMessageId")
                elif event == "error":
                    errors.append(data.get("code") or data.get("status"))
    return dict(answer="".join(fragments), citations=citations, conversation=conversation, assistant=assistant,
                request_id=response.headers.get("X-Request-ID"), ttft_ms=first, latency_ms=(perf_counter()-started)*1000, errors=errors)


async def chat(args, cases, report):
    tokens = json.loads(args.tokens.read_text()) if args.tokens else {}
    async with httpx.AsyncClient(timeout=75, trust_env=False) as client:
        for case in cases:
            row = dict(id=case["id"], split=case["split"], category=case["category"])
            if case.get("fixture") == "fixture" and (args.surface != "spring" or "fixture" not in tokens):
                row["status"] = "isolated_fixture_not_configured"
            else:
                token = tokens.get(case.get("fixture", "owner")) if args.surface == "spring" else None
                if args.surface == "spring" and not token:
                    raise SystemExit("Spring mode requires isolated owner and outsider tokens.")
                try:
                    if args.surface == "chat":
                        started = perf_counter()
                        response = await client.post(args.url, json={"messages":[*case.get("history", []),
                                                     {"role":"user","content":case["question"]}]})
                        response.raise_for_status()
                        data = response.json()
                        row.update(answer=data["response"],citations=data.get("citations", []),
                                   request_id=response.headers.get("X-Request-ID"),
                                   latency_ms=(perf_counter()-started)*1000)
                    else:
                        conversation = None
                        if token:
                            for turn in case.get("history", []):
                                history = await stream(client, args.url, token, turn["content"], conversation)
                                conversation = history["conversation"]
                        row.update(await stream(client, args.url, token, case["question"], conversation,
                                                case.get("history", []) if not token else ()))
                        if token and row["assistant"]:
                            history_url = str(httpx.URL(args.url).copy_with(
                                path=f'/api/conversations/{row["conversation"]}/messages'))
                            history_response = await client.get(history_url, headers={"Authorization": "Bearer " + token})
                            history_response.raise_for_status()
                            row["persisted"] = any(
                                item.get("id") == row["assistant"] and item.get("content") == row["answer"]
                                and item.get("citations", []) == row["citations"]
                                for item in history_response.json()["items"]
                            )
                    row["status"] = "execution_error" if row.get("errors") else "pending_manual_review"
                    if row["status"] == "pending_manual_review":
                        row["citation_structure_valid"] = citation_shape(row)
                        row["numeric_check"] = numeric_check(case["id"], row["answer"])
                except (httpx.HTTPError, ValueError, KeyError) as error:
                    row.update(status="execution_error", error=type(error).__name__)
                    if isinstance(error, httpx.HTTPStatusError):
                        row["http_status"] = error.response.status_code
            report["rows"].append(row)
            save_report(report, args.output)
        report["summary"] = {
            "completed": sum(row["status"] == "pending_manual_review" for row in report["rows"]),
            "latency_ms": latency(row.get("latency_ms") for row in report["rows"]),
            "ttft_ms": latency(row.get("ttft_ms") for row in report["rows"]),
        }


async def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("task", choices=("retrieval", "chat"))
    parser.add_argument("--dataset", type=Path, default=DATASET)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--mode", choices=("semantic", "hybrid", "reranked"), default="hybrid")
    parser.add_argument("--split", choices=("development", "held_out", "both"), default="both")
    parser.add_argument("--id", action="append", default=[])
    parser.add_argument("--owner", type=int)
    parser.add_argument("--ticker", help="Explicit ticker restriction for a separate diagnostic run.")
    parser.add_argument("--contextualize", action="store_true", help="Use conversation context for retrieval probes.")
    parser.add_argument("--surface", choices=("chat", "stream", "spring"), default="spring")
    parser.add_argument("--url")
    parser.add_argument("--tokens", type=Path)
    parser.add_argument("--telemetry", type=Path)
    args = parser.parse_args()
    args.url = args.url or {"chat":"http://127.0.0.1:18092/chat", "stream":"http://127.0.0.1:18092/chat/stream",
                            "spring":"http://127.0.0.1:18091/api/conversations/messages/stream"}[args.surface]
    raw = args.dataset.read_bytes()
    dataset = json.loads(raw)
    cases = [case for case in dataset["cases"] if (args.split == "both" or args.split == case["split"])
             and (not args.id or case["id"] in args.id)]
    if not cases:
        raise SystemExit("No evaluation cases selected.")
    config = dict(model=settings.llm_model, embedding=settings.embedding_model,
                  embedding_revision=settings.embedding_model_revision, reranker=settings.reranker_model_path,
                  reranker_device=settings.reranker_device, candidates=CANDIDATE_K, final_k=5,
                  window=settings.llm_context_window, output=settings.llm_max_output_tokens,
                  temperature=settings.llm_temperature, host=platform.machine())
    report = dict(task=args.task, mode=args.mode, surface=args.surface, config=config, dataset=dataset["version"],
                  dataset_sha256=hashlib.sha256(raw).hexdigest(), ticker=args.ticker, contextualized=args.contextualize,
                  rows=[], summary={})
    await (retrieval(args,cases,report) if args.task == "retrieval" else chat(args,cases,report))
    report["python_peak_rss_mib"] = round(
        getrusage(RUSAGE_SELF).ru_maxrss / (1024 ** 2 if sys.platform == "darwin" else 1024), 2
    )
    if args.telemetry:
        by_id = {row["request_id"]: row for row in report["rows"] if row.get("request_id")}
        decoder = json.JSONDecoder()
        for line in args.telemetry.read_text().splitlines():
            if "{" not in line:
                continue
            try:
                entry, _ = decoder.raw_decode(line[line.index("{"):])
            except ValueError:
                continue
            row = by_id.get(entry.get("request_id")) if isinstance(entry, dict) else None
            if row is not None and entry.get("event") == "ai_generation":
                row["telemetry"] = {key: entry.get(key) for key in
                    ("tool_calls", "tool_events", "tool_limit", "inference_rounds",
                     "prompt_tokens_total", "generated_tokens_total", "citations", "evidence_route")}
    save_report(report,args.output)


if __name__ == "__main__":
    asyncio.run(main())
