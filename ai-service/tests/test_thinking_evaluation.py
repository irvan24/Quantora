import asyncio
import json
from types import SimpleNamespace

import httpx
import pytest

from app.evaluations.runner import DATASET_PATH, load_dataset
from app.evaluations.scoring import BaselineEvaluator
from app.evaluations.thinking import (
    EvaluationChatService, apply_blind_reviews, blind_packet, comparison_summary, evaluate_case,
)
from app.services import chat_service


@pytest.mark.parametrize("thinking", [True, False])
def test_comparison_sets_wire_think_and_only_keeps_visible_output(monkeypatch, thinking):
    def upstream(request):
        payload = json.loads(request.content)
        assert payload["think"] is thinking
        assert payload["stream"] is True
        assert payload["options"]["num_predict"] == 1024
        assert payload["messages"][0]["role"] == "system"
        entries = [
            {"message": {"role": "assistant", "content": "", "thinking": "private"}, "done": False},
            {"message": {"role": "assistant", "content": "Visible"}, "done": False},
            {"message": {"role": "assistant", "content": ""}, "done": True,
             "done_reason": "length", "prompt_eval_count": 8, "eval_count": 1024},
        ]
        return httpx.Response(200, content="\n".join(map(json.dumps, entries)) + "\n")

    model = chat_service.ChatOllama
    monkeypatch.setattr(chat_service, "ChatOllama", lambda *, async_client_kwargs, **kwargs: model(
        async_client_kwargs={**async_client_kwargs, "transport": httpx.MockTransport(upstream)}, **kwargs
    ))
    service = EvaluationChatService(thinking, 1024)
    def encode(prompt, **_kwargs):
        assert (" /think<|im_end|>" if thinking else " /no_think<|im_end|>") in prompt
        return SimpleNamespace(ids=[1])

    service.context.tokenizer = SimpleNamespace(encode=encode)
    case = load_dataset(DATASET_PATH)[0][0]
    row = asyncio.run(evaluate_case(service, case, BaselineEvaluator()))
    assert row["response"] == "Visible"
    assert row["reasoning_content_observed"] is thinking
    assert row["token_metrics"]["generated_tokens"] == 1024
    assert row["token_metrics"]["reasoning_tokens"] is None
    assert row["ttft_ms"] >= 0
    assert "private" not in json.dumps(row)
    summary = comparison_summary([row], 1)
    assert summary["success_rate_all_attempted"] == 0
    assert summary["pass_rate"] is None
    assert summary["generation_limit_stops"] == 1


def test_blinded_packet_omits_mode_and_metrics_and_applies_verdict():
    row = {
        "id": "test", "status": "pending_manual_review", "category": "financial_knowledge",
        "expected_answer": "reference", "criteria": ["criterion"], "response": "answer", "error": None,
        "latency_ms": 10, "ttft_ms": 5, "token_metrics": {
            "prompt_tokens": 2, "generated_tokens": 3, "tokens_per_second": 10, "provider_completion_reason": "stop",
        },
    }
    report = {"selected_case_ids": ["test"], "results": {"thinking": [row.copy()], "non_thinking": [row.copy()]}}
    packet, key = blind_packet(report, "seed")
    assert len(packet) == 2
    assert set(packet[0]) == {"id", "criteria", "expected_answer", "response", "review_id"}
    alias = packet[0]["review_id"]
    apply_blind_reviews(report, key, {alias: {"status": "passed", "explanation": "Meets the criterion."}})
    assert report["results"][key[alias]["mode"]][0]["status"] == "passed"
    assert sum(group["pending_manual_review"] for group in report["summary"].values()) == 1


def test_paired_outcomes_requires_quality_verdicts_in_both_modes():
    from app.evaluations.thinking import paired_outcomes

    result = paired_outcomes({
        "thinking": [{"id": "a", "status": "passed"}, {"id": "b", "status": "failed"},
                     {"id": "c", "status": "passed"}],
        "non_thinking": [{"id": "a", "status": "failed"}, {"id": "b", "status": "passed"},
                         {"id": "c", "status": "execution_error"}],
    })
    assert result == {"thinking_pass_non_thinking_fail": ["a"], "non_thinking_pass_thinking_fail": ["b"]}


def test_timeout_after_visible_text_preserves_partial_answer_without_grading():
    from app.services.chat_service import GenerationTimeoutError

    async def stream(_messages, metrics):
        metrics.first_text()
        yield "partial"
        raise GenerationTimeoutError

    service = SimpleNamespace(chain=SimpleNamespace(reasoning_seen=False),
                              stream_max_seconds=1, stream_response=stream)
    row = asyncio.run(evaluate_case(service, load_dataset(DATASET_PATH)[0][0], BaselineEvaluator()))
    assert row["response"] == "partial"
    assert row["status"] == "execution_error"
    assert row["error"] == "generation_timeout"
    assert row["review_source"] is None
