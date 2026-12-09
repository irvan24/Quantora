import asyncio
import json
from types import SimpleNamespace
from unittest.mock import AsyncMock

import pytest

from app.core.telemetry import GenerationMetrics
from app.services.tool_service import ToolService


@pytest.mark.parametrize(("name", "args", "expected"), [
    ("percentage_growth", {"amount": 5000, "percentage": 12}, "5600.00"),
    ("percentage_growth", {"amount": "1.005", "percentage": 0}, "1.00"),
    ("percentage_growth", {"amount": "1.015", "percentage": 0}, "1.02"),
    ("percentage_change", {"initial_value": 80, "final_value": 100}, "25.0000"),
    ("compound_growth", {"initial_amount": 1000, "annual_rate": 10, "years": 2}, "1210.00"),
    ("cagr", {"initial_value": 100, "final_value": 121, "years": 2}, "10.0000"),
    ("roi", {"initial_investment": 80, "final_net_value": 100}, "25.0000"),
])
def test_decimal_tools(name, args, expected):
    service = ToolService()
    metrics = GenerationMetrics("test", False, 0, 0)
    reply, result = asyncio.run(service.execute(
        {"name": f"calculate_{name}", "args": args, "id": "test-call"}, set(), metrics,
    ))
    assert reply.tool_call_id == "test-call"
    assert result["value"] == expected
    assert json.loads(reply.content) == result
    assert set(result) == {"value", "unit", "inputs", "assumptions"}
    assert metrics.tool_events[0]["status"] == "ok"


@pytest.mark.parametrize(("name", "args", "error"), [
    ("unregistered", {}, "unknown_tool"),
    ("calculate_percentage_growth", {"amount": 1}, "invalid_arguments"),
    ("calculate_percentage_growth", {"amount": 1, "percentage": "NaN"}, "invalid_arguments"),
    ("calculate_percentage_growth", {"amount": 10**13, "percentage": 10}, "invalid_arguments"),
    ("calculate_percentage_change", {"initial_value": 0, "final_value": 5}, "invalid_arguments"),
    ("calculate_compound_growth", {"initial_amount": 1, "annual_rate": -101, "years": 2}, "invalid_arguments"),
    ("calculate_cagr", {"initial_value": 1, "final_value": -1, "years": 1}, "invalid_arguments"),
    ("calculate_cagr", {"initial_value": 1, "final_value": 1, "years": 0}, "invalid_arguments"),
])
def test_bounds_and_unknown_tool(name, args, error):
    service = ToolService()
    reply, result = asyncio.run(service.execute({"name": name, "args": args, "id": "id"}, set(),
                                                GenerationMetrics("test", False, 0, 0)))
    assert result == {"error": error}
    assert reply.status == "error"


def test_duplicate_is_rejected_and_execution_failure_is_redacted(monkeypatch):
    service = ToolService()
    name = "calculate_percentage_growth"
    tool = service.tools[name]
    failed = AsyncMock(side_effect=RuntimeError("private"))
    monkeypatch.setitem(service.tools, name, SimpleNamespace(
        args=tool.args, args_schema=tool.args_schema, ainvoke=failed,
    ))
    seen = set()
    metrics = GenerationMetrics("test", False, 0, 0)
    payload = {"name": name, "args": {"amount": 10, "percentage": 12}, "id": "id"}
    assert asyncio.run(service.execute(payload, seen, metrics))[1] == {"error":"execution_failed"}
    assert asyncio.run(service.execute(payload, seen, metrics))[1] == {"error":"duplicate_call"}
    assert failed.await_count == 1
    assert "private" not in repr(metrics.tool_events)
