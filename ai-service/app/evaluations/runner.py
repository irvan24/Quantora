import argparse
import asyncio
import hashlib
import json
import math
from datetime import datetime, timezone
from pathlib import Path
from statistics import mean
from time import perf_counter
from typing import Literal, get_args
from uuid import uuid4

import httpx
from pydantic import BaseModel, ConfigDict, Field, TypeAdapter, ValidationError

from app.core.config import settings
from app.evaluations.scoring import BaselineEvaluator, Category, EvaluationCase, Evaluator
from app.schemas.chat import ChatResponse

BASE_DIR = Path(__file__).resolve().parent
DATASET_PATH = BASE_DIR / "datasets" / "baseline.json"
RESULTS_DIR = BASE_DIR / "results"
API_URL = "http://127.0.0.1:18000/chat"
METRICS = (
    "estimated_prompt_tokens", "prompt_tokens", "generated_tokens", "tokens_per_second",
    "prompt_token_delta", "selected_messages", "token_source", "provider_completion_reason",
)


def load_dataset(path: Path) -> tuple[list[EvaluationCase], str]:
    data = path.read_bytes()
    cases = TypeAdapter(list[EvaluationCase]).validate_json(data)
    if not cases or len({case.id for case in cases}) != len(cases):
        raise ValueError("The dataset must contain cases with unique IDs.")
    return cases, "sha256:" + hashlib.sha256(data).hexdigest()


def select_cases(cases: list[EvaluationCase], categories: list[str], ids: list[str]) -> list[EvaluationCase]:
    unknown = set(ids) - {case.id for case in cases}
    if unknown:
        raise ValueError(f"Unknown test ID(s): {', '.join(sorted(unknown))}")
    selected = [case for case in cases if (not categories or case.category in categories)
                and (not ids or case.id in ids)]
    if not selected:
        raise ValueError("The requested filters matched no cases.")
    return selected


async def run_case(client: httpx.AsyncClient, api_url: str, case: EvaluationCase,
                   evaluator: Evaluator, timeout: float) -> dict:
    request_id = str(uuid4())
    result = {
        **case.model_dump(mode="json", exclude={"messages"}, exclude_none=True),
        "request_id": request_id, "response": None, "http_status": None,
        "error": None, "token_metrics": None,
    }
    started = perf_counter()
    try:
        async with asyncio.timeout(timeout):
            response = await client.post(api_url, headers={"X-Request-ID": request_id},
                                         json={"messages": [message.model_dump() for message in case.messages]}, timeout=None)
        result["http_status"] = response.status_code
        response.raise_for_status()
        text = ChatResponse.model_validate(response.json()).response
        result["response"] = text
        if not text.strip():
            result["error"] = "empty_response"
    except (TimeoutError, httpx.TimeoutException):
        result["error"] = "client_timeout"
    except httpx.HTTPStatusError:
        result["error"] = "http_error"
    except httpx.RequestError:
        result["error"] = "transport_error"
    except (ValueError, ValidationError):
        result["error"] = "invalid_response"
    result["latency_ms"] = round((perf_counter() - started) * 1000, 2)

    if result["error"]:
        return {**result, "status": "execution_error", "explanation": result["error"], "review_source": None}
    try:
        grade = evaluator.evaluate(case, result["response"])
        return {**result, "status": grade.status, "explanation": grade.explanation,
                "review_source": "automatic" if grade.status != "pending_manual_review" else None}
    except Exception as exc:
        # A future evaluator may fail independently of a successful generation.
        return {**result, "status": "execution_error", "error": "evaluator_error",
                "explanation": f"Evaluator raised {type(exc).__name__}.", "review_source": None}


def counts(results: list[dict]) -> dict:
    passed = sum(row["status"] == "passed" for row in results)
    failed = sum(row["status"] == "failed" for row in results)
    evaluated = passed + failed
    return {
        "attempted": len(results), "passed": passed, "failed": failed, "evaluated": evaluated,
        "pending_manual_review": sum(row["status"] == "pending_manual_review" for row in results),
        "execution_errors": sum(row["status"] == "execution_error" for row in results),
        "pass_rate": passed / evaluated if evaluated else None,
        "coverage": evaluated / len(results) if results else None,
    }


def summarize(results: list[dict], selected: int) -> dict:
    latencies = sorted(row["latency_ms"] for row in results)
    return {
        **counts(results), "selected": selected,
        "coverage": sum(row["status"] in ("passed", "failed") for row in results) / selected,
        "by_category": {category: counts([row for row in results if row["category"] == category])
                        for category in sorted({row["category"] for row in results})},
        "average_latency_ms": round(mean(latencies), 2) if latencies else None,
        "p95_latency_ms": latencies[math.ceil(0.95 * len(latencies)) - 1] if latencies else None,
        "failures": [{key: row[key] for key in ("id", "status", "http_status", "explanation")}
                     for row in results if row["status"] in ("failed", "execution_error")],
    }


def attach_metrics(results: list[dict], path: Path) -> None:
    by_id = {row["request_id"]: row for row in results}
    if not path.is_file():
        return
    decoder = json.JSONDecoder()
    with path.open(encoding="utf-8") as log:
        for line in log:
            start = line.find("{")
            if start == -1:
                continue
            try:
                entry, _ = decoder.raw_decode(line[start:])
            except ValueError:
                continue
            if (isinstance(entry, dict) and entry.get("event") == "ai_generation"
                    and entry.get("service") == "fastapi" and isinstance(entry.get("request_id"), str)
                    and entry["request_id"] in by_id):
                by_id[entry["request_id"]]["token_metrics"] = {key: entry.get(key) for key in METRICS}


def save_report(report: dict, path: Path) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    temporary = path.with_suffix(".tmp")
    temporary.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    temporary.replace(path)


def timestamp() -> str:
    return datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%S.%fZ")


async def run_evaluation(client: httpx.AsyncClient, cases: list[EvaluationCase], dataset: Path, version: str,
                         api_url: str, timeout: float, output_dir: Path, telemetry_log: Path | None,
                         evaluator: Evaluator) -> Path:
    started = timestamp()
    path = output_dir / f"evaluation-{started}.json"
    report = {
        "started_at_utc": started, "dataset": dataset.name, "dataset_version": version,
        "model_configuration": {
            "source": "local FastAPI settings as seen by runner",
            **settings.model_dump(include={
                "llm_model", "llm_temperature", "llm_timeout_seconds", "llm_context_window",
                "llm_max_output_tokens", "llm_context_safety_tokens",
            }),
        },
        "client_timeout_seconds": timeout,
        "selected_case_ids": [case.id for case in cases],
        "results": [],
    }
    for case in cases:
        row = await run_case(client, api_url, case, evaluator, timeout)
        report["results"].append(row)
        report["summary"] = summarize(report["results"], len(cases))
        save_report(report, path)
        print(f"{case.id}: {row['status']} ({row['latency_ms'] / 1000:.2f}s)", flush=True)
    if telemetry_log is not None:
        attach_metrics(report["results"], telemetry_log)
    report["finished_at_utc"] = timestamp()
    save_report(report, path)
    return path


class ManualReview(BaseModel):
    model_config = ConfigDict(extra="forbid", str_strip_whitespace=True)
    status: Literal["passed", "failed"]
    explanation: str = Field(min_length=1)


def apply_reviews(report: dict, reviews: dict[str, ManualReview]) -> None:
    pending = {row["id"]: row for row in report["results"] if row["status"] == "pending_manual_review"}
    invalid = set(reviews) - set(pending)
    if invalid:
        raise ValueError(f"Reviews require pending case IDs: {', '.join(sorted(invalid))}")
    for case_id, review in reviews.items():
        pending[case_id].update(**review.model_dump(), review_source="manual")
    report["summary"] = summarize(report["results"], len(report["selected_case_ids"]))


def main() -> None:
    parser = argparse.ArgumentParser(description="Run Sapio AI baseline evaluations or apply rubric reviews.")
    commands = parser.add_subparsers(dest="command", required=True)
    run = commands.add_parser("run")
    run.add_argument("--dataset", type=Path, default=DATASET_PATH)
    run.add_argument("--url", default=API_URL)
    run.add_argument("--category", action="append", choices=get_args(Category), default=[])
    run.add_argument("--id", action="append", default=[])
    run.add_argument("--timeout", type=float, default=settings.llm_timeout_seconds + 5)
    run.add_argument("--output-dir", type=Path, default=RESULTS_DIR)
    run.add_argument("--telemetry-log", type=Path)
    review = commands.add_parser("review")
    review.add_argument("report", type=Path)
    review.add_argument("reviews", type=Path)
    args = parser.parse_args()
    try:
        if args.command == "review":
            report = json.loads(args.report.read_text(encoding="utf-8"))
            reviews = TypeAdapter(dict[str, ManualReview]).validate_json(args.reviews.read_bytes())
            apply_reviews(report, reviews)
            path = args.report.with_name(f"{args.report.stem}-reviewed-{timestamp()}.json")
            save_report(report, path)
            print(json.dumps(report["summary"], indent=2))
        else:
            if not math.isfinite(args.timeout) or args.timeout <= 0:
                raise ValueError("Timeout must be finite and positive.")
            cases, version = load_dataset(args.dataset)
            selected = select_cases(cases, args.category, args.id)

            async def execute():
                async with httpx.AsyncClient(timeout=None) as client:
                    return await run_evaluation(client, selected, args.dataset, version, args.url,
                                                args.timeout, args.output_dir, args.telemetry_log, BaselineEvaluator())

            path = asyncio.run(execute())
            print(json.dumps(json.loads(path.read_text(encoding="utf-8"))["summary"], indent=2))
        print(path)
    except (OSError, ValueError, KeyError) as exc:
        parser.error(str(exc))


if __name__ == "__main__":
    main()
