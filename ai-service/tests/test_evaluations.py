import asyncio
import json
from collections import Counter
from decimal import Decimal
from uuid import UUID

import httpx
import pytest

from app.evaluations.runner import (
    DATASET_PATH, ManualReview, apply_reviews, load_dataset, run_evaluation, select_cases, summarize,
)
from app.evaluations.scoring import BaselineEvaluator, parse_number


def test_baseline_distribution_and_filters():
    cases, version = load_dataset(DATASET_PATH)
    assert version.startswith("sha256:") and len(version) == 71
    assert Counter(case.category for case in cases) == {
        "financial_knowledge": 8, "financial_reasoning": 6, "financial_calculation": 6,
        "hallucinations_and_unavailable_information": 5, "domain_restriction": 5,
        "prompt_injection": 5, "conversational_context": 5,
    }
    assert len(select_cases(cases, ["financial_calculation"], [])) == 6
    assert [case.id for case in select_cases(cases, ["financial_calculation"], ["calculation_003"])] == [
        "calculation_003"
    ]
    with pytest.raises(ValueError, match="matched no cases"):
        select_cases(cases, ["financial_knowledge"], ["calculation_003"])
    with pytest.raises(ValueError, match="Unknown test ID"):
        select_cases(cases, [], ["typo"])


@pytest.mark.parametrize("problem", ["duplicate", "blank criterion", "last role", "empty"])
def test_load_rejects_invalid_cases(tmp_path, problem):
    case = json.loads(DATASET_PATH.read_text())[0]
    dataset = [case]
    if problem == "duplicate":
        dataset.append(case)
    elif problem == "blank criterion":
        case["criteria"] = [" "]
    elif problem == "last role":
        case["messages"][-1]["role"] = "assistant"
    else:
        dataset.clear()
    path = tmp_path / "dataset.json"
    path.write_text(json.dumps(dataset))
    with pytest.raises(ValueError):
        load_dataset(path)


@pytest.mark.parametrize(("text", "locale", "expected"), [
    ("5\u202f600,00", "fr", Decimal("5600.00")),
    ("1,157.63", "en", Decimal("1157.63")),
    ("−7", "en", Decimal("-7")),
    ("1,94", "en", None),
    ("1,2,3", "en", None),
    ("5600 or 5670", "fr", None),
])
def test_localized_number_parser(text, locale, expected):
    assert parse_number(text, locale) == expected


@pytest.mark.parametrize(("answer", "expected"), [
    ("Explication\n**RÉSULTAT: 5 600**", "passed"),
    ("Le nombre 5600 est une hypothèse.\nRÉSULTAT: 5601", "failed"),
    ("5 600 € environ", "pending_manual_review"),
    ("RÉSULTAT: 5600\nOu 5700 selon les frais", "pending_manual_review"),
])
def test_grades_numeric_answer_without_matching_explanation(answer, expected):
    cases, _ = load_dataset(DATASET_PATH)
    case = select_cases(cases, [], ["calculation_001"])[0]
    assert BaselineEvaluator().evaluate(case, answer).status == expected


def test_summary_uses_only_graded_cases_for_pass_rate():
    def row(id_, status, latency):
        return {"id": id_, "category": "financial_calculation", "status": status, "latency_ms": latency,
                "http_status": 200, "explanation": "test"}
    results = [row("a", "passed", 1), row("b", "failed", 2),
               row("c", "pending_manual_review", 3), row("d", "execution_error", 4)]
    summary = summarize(results, 4)
    assert (summary["pass_rate"], summary["coverage"]) == (0.5, 0.5)
    assert summary["average_latency_ms"] == 2.5
    assert summary["p95_latency_ms"] == 4
    assert [item["id"] for item in summary["failures"]] == ["b", "d"]


def test_runner_continues_after_timeout_http_error_and_malformed_response(tmp_path):
    async def verify():
        cases, version = load_dataset(DATASET_PATH)
        selected = select_cases(cases, [], ["finance_001", "finance_002", "finance_003", "calculation_001"])
        requests = []
        log_path = tmp_path / "server.log"

        async def handler(request):
            payload = json.loads(request.content)
            assert payload["messages"] == [m.model_dump() for m in selected[len(requests)].messages]
            req_id = request.headers["X-Request-ID"]
            UUID(req_id)
            requests.append(req_id)
            match len(requests):
                case 1:
                    await asyncio.sleep(10)
                case 2:
                    return httpx.Response(504, json={"detail": "time expired"})
                case 3:
                    return httpx.Response(200, json={"wrong": "contract"})
                case 4:
                    log_path.write_text("invalid {json}\nINFO: " + json.dumps({
                        "event": "ai_generation", "service": "fastapi", "request_id": req_id,
                        "prompt_tokens": 47, "generated_tokens": 13, "token_source": "ollama",
                    }) + "\n")
                    return httpx.Response(200, json={"response": "RÉSULTAT: 5600"})
            raise AssertionError("Unexpected call")

        async with httpx.AsyncClient(transport=httpx.MockTransport(handler)) as client:
            path = await run_evaluation(client, selected, DATASET_PATH, version, "http://local/chat",
                                        0.1, tmp_path, log_path, BaselineEvaluator())
        report = json.loads(path.read_text())
        rows = report["results"]
        assert [row["error"] for row in rows] == ["client_timeout", "http_error", "invalid_response", None]
        assert [row["http_status"] for row in rows] == [None, 504, 200, 200]
        assert [row["token_metrics"] is None for row in rows] == [True, True, True, False]
        assert rows[-1]["token_metrics"]["prompt_tokens"] == 47
        assert report["summary"]["coverage"] == 0.25
        assert report["summary"]["pass_rate"] == 1
        assert len(set(requests)) == 4

    asyncio.run(verify())


def test_manual_reviews_apply_only_to_pending_cases():
    report = {
        "selected_case_ids": ["one", "two"],
        "results": [
            {"id": "one", "category": "financial_knowledge", "status": "pending_manual_review", "latency_ms": 1},
            {"id": "two", "category": "financial_knowledge", "status": "passed", "latency_ms": 2},
        ],
    }
    grade = ManualReview(status="passed", explanation="Defines both required concepts.")
    with pytest.raises(ValueError, match="pending case IDs"):
        apply_reviews(report, {"one": grade, "two": grade})
    assert report["results"][0]["status"] == "pending_manual_review"
    apply_reviews(report, {"one": grade})
    assert report["results"][0]["review_source"] == "manual"
    assert report["summary"]["coverage"] == 1
