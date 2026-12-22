"""Local paired comparison through Sapio's LangChain streaming inference path."""

import argparse
import asyncio
import json
import platform
import random
from pathlib import Path
from statistics import median
from time import perf_counter
from uuid import uuid4

import httpx
from langchain_core.prompts import ChatPromptTemplate, MessagesPlaceholder
from langchain_ollama import ChatOllama
from pydantic import TypeAdapter

from app.core.config import settings
from app.core.telemetry import GenerationMetrics
from app.evaluations.runner import (
    DATASET_PATH, RESULTS_DIR, ManualReview, apply_reviews, load_dataset, save_report, select_cases,
    summarize, timestamp,
)
from app.evaluations.scoring import BaselineEvaluator, EvaluationCase, Evaluator
from app.schemas.chat import ChatMessage
from app.prompts.chats import SYSTEM_PROMPT
from app.services.bedrock import GenerationTimeoutError
from app.services.context_service import ContextBudgetError, ContextService


class Observation:
    def __init__(self, chain):
        self.chain = chain
        self.reasoning_seen = False

    async def astream(self, history):
        async for chunk in self.chain.astream(history):
            self.reasoning_seen |= bool(chunk.additional_kwargs.get("reasoning_content"))
            yield chunk


class EvaluationChatService:
    """Historical Ollama experiment kept separate from the deployed chat."""

    def __init__(self, thinking: bool, output_tokens: int):
        self.context = ContextService(settings)
        self.context.prompt_budget = settings.llm_context_window - output_tokens - settings.llm_context_safety_tokens
        self.timeout_seconds = settings.llm_timeout_seconds
        self.stream_max_seconds = settings.llm_stream_max_seconds
        model = ChatOllama(
            model=settings.ollama_eval_model, base_url=settings.ollama_base_url,
            temperature=settings.llm_temperature, num_ctx=settings.llm_context_window,
            num_predict=output_tokens, reasoning=thinking, async_client_kwargs={},
        )
        prompt = ChatPromptTemplate.from_messages([
            ("system", SYSTEM_PROMPT), MessagesPlaceholder("history"),
        ])
        self.chain = Observation(prompt | model)

    async def stream_response(self, messages, metrics):
        from contextlib import aclosing

        prepared = await asyncio.to_thread(self.context.prepare, messages)
        metrics.estimated_prompt_tokens = prepared.estimated_prompt_tokens
        metrics.selected_messages = len(prepared.messages)
        history = [(message.role, message.content) for message in prepared.messages]
        async with aclosing(self.chain.astream({"history": history})) as stream:
            while True:
                async with asyncio.timeout(self.timeout_seconds):
                    chunk = await anext(stream, None)
                if chunk is None:
                    return
                if chunk.response_metadata.get("done"):
                    metrics.ollama_evaluation_usage(chunk.response_metadata)
                if chunk.text:
                    metrics.first_text()
                    yield chunk.text


async def evaluate_case(service: EvaluationChatService, case: EvaluationCase, evaluator: Evaluator) -> dict:
    metrics = GenerationMetrics.begin(str(uuid4()), True, case.messages)
    service.chain.reasoning_seen = False
    started = perf_counter()
    parts = []
    error = None
    try:
        # Match the hard streaming deadline even while the iterator is between chunks.
        async with asyncio.timeout(service.stream_max_seconds):
            async for delta in service.stream_response(case.messages, metrics):
                parts.append(delta)
    except (TimeoutError, GenerationTimeoutError, httpx.TimeoutException):
        error = "generation_timeout"
    except (httpx.NetworkError, httpx.RemoteProtocolError):
        error = "ollama_unavailable"
    except ContextBudgetError:
        error = "context_budget"
    except Exception as exc:
        error = f"unexpected_{type(exc).__name__}"
    latency = round((perf_counter() - started) * 1000, 2)
    answer = "".join(parts)
    if not error and not answer.strip():
        error = "empty_response"
    grade = evaluator.evaluate(case, answer) if error is None else None
    return {
        **case.model_dump(mode="json", exclude={"messages"}, exclude_none=True),
        "request_id": metrics.request_id,
        "http_status": None,
        "response": answer,
        "status": grade.status if grade else "execution_error",
        "explanation": grade.explanation if grade else error,
        "review_source": "automatic" if grade and grade.status != "pending_manual_review" else None,
        "error": error, "latency_ms": latency, "ttft_ms": metrics.first_text_ms,
        "reasoning_content_observed": service.chain.reasoning_seen,
        "token_metrics": {
            "prompt_tokens": metrics.prompt_tokens,
            "estimated_prompt_tokens": metrics.estimated_prompt_tokens,
            "generated_tokens": metrics.generated_tokens,
            "provider_completion_reason": metrics.provider_reason,
            "tokens_per_second": metrics.tokens_per_second,
            "selected_messages": metrics.selected_messages,
            "reasoning_tokens": None, "visible_answer_tokens": None,
        },
    }


def comparison_summary(rows, selected):
    summary = summarize(rows, selected)
    summary["success_rate_all_attempted"] = summary["passed"] / len(rows) if rows else None
    summary["median_latency_ms"] = median(row["latency_ms"] for row in rows) if rows else None
    for field in ("ttft_ms", "prompt_tokens", "generated_tokens", "tokens_per_second"):
        values = [value for row in rows
                  if (value := (row if field == "ttft_ms" else row["token_metrics"])[field]) is not None]
        summary[field] = {
            "available": len(values), "mean": round(sum(values) / len(values), 2) if values else None,
        }
    summary["generation_limit_stops"] = sum(
        row["token_metrics"]["provider_completion_reason"] == "length" for row in rows
    )
    summary["empty_responses"] = sum(row["error"] == "empty_response" for row in rows)
    summary["timeouts"] = sum(row["error"] == "generation_timeout" for row in rows)
    return summary


async def run(output: Path, ids: list[str], output_tokens: int):
    cases, version = load_dataset(DATASET_PATH)
    cases = select_cases(cases, [], ids)
    modes = {name: EvaluationChatService(value, output_tokens)
             for name, value in (("thinking", True), ("non_thinking", False))}
    # Same tokenizer, prompt, LLM tag and machine; both variants use the streaming service.
    modes["non_thinking"].context = modes["thinking"].context
    evaluator = BaselineEvaluator()
    async with httpx.AsyncClient(base_url=settings.ollama_base_url) as client:
        version_response = await client.get("/api/version")
        version_response.raise_for_status()
        tags_response = await client.get("/api/tags")
        tags_response.raise_for_status()
        digest = next(model["digest"] for model in tags_response.json()["models"] if model["name"] == settings.ollama_eval_model)
    now = timestamp()
    path = output / f"thinking-comparison-{now}.json"
    report = {
        "started_at_utc": now, "dataset": DATASET_PATH.name, "dataset_version": version,
        "selected_case_ids": [case.id for case in cases],
        "model_configuration": {
            "model": settings.ollama_eval_model, "model_digest": digest, "ollama_version": version_response.json()["version"],
            "machine": platform.machine(), "temperature": settings.llm_temperature,
            "num_ctx": settings.llm_context_window, "num_predict": output_tokens,
            "context_safety_tokens": settings.llm_context_safety_tokens,
            "first_text_timeout_seconds": settings.llm_timeout_seconds,
            "hard_timeout_seconds": settings.llm_stream_max_seconds,
            "transport": "EvaluationChatService → LangChain astream → Ollama /api/chat NDJSON",
            "think": {"thinking": True, "non_thinking": False},
            "order": "alternating first mode by case",
        },
        "results": {mode: [] for mode in modes},
    }

    warmup = cases[0].model_copy(update={
        "messages": [ChatMessage(role="user", content="Define a bond coupon in one short sentence.")],
    })
    for name, service in modes.items():
        row = await evaluate_case(service, warmup, evaluator)
        print(f"warmup {name}: {row['latency_ms']} ms ({row['error'] or 'completed'})", flush=True)
    for index, case in enumerate(cases):
        order = list(modes) if index % 2 == 0 else list(reversed(modes))
        for name in order:
            row = await evaluate_case(modes[name], case, evaluator)
            report["results"][name].append(row)
            report["summary"] = {
                mode: comparison_summary(rows, len(cases)) for mode, rows in report["results"].items()
            }
            save_report(report, path)
            print(f"{case.id} {name}: {row['status']} ({row['latency_ms'] / 1000:.2f}s)", flush=True)
    report["finished_at_utc"] = timestamp()
    save_report(report, path)
    print(path, flush=True)


def blind_packet(report: dict, seed: str) -> tuple[list[dict], dict]:
    """Separate response/rubric pairs from their mode and performance metadata."""
    randomizer = random.Random(seed)
    results = report["results"]
    packet, key = [], {}
    for case_id in report["selected_case_ids"]:
        rows = [(mode, row) for mode, group in results.items() for row in group if row["id"] == case_id]
        if len(rows) != len(results):
            continue
        randomizer.shuffle(rows)
        for index, (mode, row) in enumerate(rows):
            if row["status"] != "pending_manual_review":
                continue
            alias = f"{case_id}-{index + 1}"
            packet.append({field: row[field] for field in ("id", "criteria", "expected_answer", "response")}
                          | {"review_id": alias})
            key[alias] = {"mode": mode, "case_id": case_id}
    return packet, key


def paired_outcomes(results: dict) -> dict:
    by_mode = {mode: {row["id"]: row["status"] for row in rows} for mode, rows in results.items()}
    thinking = by_mode["thinking"]
    non_thinking = by_mode["non_thinking"]
    return {
        "thinking_pass_non_thinking_fail": sorted(
            case_id for case_id in thinking.keys() & non_thinking.keys()
            if (thinking[case_id], non_thinking[case_id]) == ("passed", "failed")
        ),
        "non_thinking_pass_thinking_fail": sorted(
            case_id for case_id in thinking.keys() & non_thinking.keys()
            if (thinking[case_id], non_thinking[case_id]) == ("failed", "passed")
        ),
    }


def apply_blind_reviews(report: dict, key: dict, reviews: dict) -> None:
    grades = TypeAdapter(dict[str, ManualReview]).validate_python(reviews)
    if grades.keys() - key.keys():
        raise ValueError("Unknown blind review ID.")
    for mode, rows in report["results"].items():
        selected = {key[alias]["case_id"]: grade for alias, grade in grades.items() if key[alias]["mode"] == mode}
        apply_reviews({"results": rows, "selected_case_ids": report["selected_case_ids"]}, selected)
    report["paired_outcomes"] = paired_outcomes(report["results"])
    report["summary"] = {
        mode: comparison_summary(rows, len(report["selected_case_ids"]))
        for mode, rows in report["results"].items()
    }


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--blind", type=Path, help="Export blinded rubric and separate answer key for a raw report.")
    parser.add_argument("--grade", type=Path, help="Raw report to annotate from a blind review.")
    parser.add_argument("--key", type=Path)
    parser.add_argument("--reviews", type=Path)
    parser.add_argument("--id", action="append", default=[])
    parser.add_argument("--output-dir", type=Path, default=RESULTS_DIR)
    parser.add_argument("--output-tokens", type=int, default=settings.llm_max_output_tokens)
    args = parser.parse_args()
    if args.blind and args.grade:
        parser.error("Choose either --blind or --grade.")
    if args.blind:
        report = json.loads(args.blind.read_bytes())
        packet, key = blind_packet(report, uuid4().hex)
        save_report(packet, args.blind.with_name(f"{args.blind.stem}-blind.json"))
        save_report(key, args.blind.with_name(f"{args.blind.stem}-review-key.json"))
        return
    if args.grade:
        if not (args.key and args.reviews):
            parser.error("--grade requires --key and --reviews.")
        report = json.loads(args.grade.read_bytes())
        apply_blind_reviews(report, json.loads(args.key.read_bytes()), json.loads(args.reviews.read_bytes()))
        reviewed = args.grade.with_name(f"{args.grade.stem}-reviewed-{timestamp()}.json")
        save_report(report, reviewed)
        print(reviewed)
        return
    if not 0 < args.output_tokens < settings.llm_context_window - settings.llm_context_safety_tokens:
        parser.error("Output token budget must leave room for the prompt.")
    asyncio.run(run(args.output_dir, args.id, args.output_tokens))


if __name__ == "__main__":
    main()
