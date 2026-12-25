import asyncio
import json

import httpx
import pytest

from app.clients.financial_client import FinancialClient, financial_client
from app.core.telemetry import GenerationMetrics
from app.services.tool_service import ToolService
from app.tools.financial_data import FinancialStatements
from test_chat import MESSAGES, client, mock_bedrock, bedrock_fixture_chunk, bedrock_fixture_tool_call, sse_events

SOURCE = {"provider": "fixture", "retrievedAt": "2026-01-01T00:00:00Z"}
PROFILE = {"symbol": "DEMO", "name": "Demo Systems", "exchange": "NASDAQ",
           "currency": "USD", "sector": "Technology", "industry": "Software"}


def statements(rows):
    return {"status": "available", **SOURCE, "data": {
        "symbol": "DEMO", "listing": {"exchange": "NASDAQ"}, "period": "annual", "facts": [
            {"metric": "revenue", "value": str(value), "currency": currency, "unit": "currency", "scale": 1,
             "fiscalYear": str(year), "periodEnd": f"{year}-12-31", "fiscalPeriod": "FY", "status": "available"}
            for year, value, currency in rows
        ],
    }}


@pytest.mark.parametrize("endpoint", ["/chat", "/chat/stream"])
def test_profile_uses_attempt_grant_without_exposing_model_draft(client, monkeypatch, endpoint):
    payloads = []
    calls = []

    async def lookup(request):
        calls.append(request)
        assert request.url.path == "/internal/ai/financial/profile"
        assert request.headers["X-Financial-Grant"] == "synthetic"
        assert request.headers["X-Financial-Sequence"] == "1"
        assert request.headers["X-Request-ID"] == "a42e8970-c649-413d-99ab-f01a5a8b90f8"
        assert json.loads(request.content) == {"symbol": "DEMO"}
        return httpx.Response(200, json={"status": "available", **SOURCE, "data": PROFILE})

    def model(request):
        payload = json.loads(request.content)
        payloads.append(payload)
        assert len(payload["tools"]) == 8
        assert payload["inferenceConfig"]["maxTokens"] == 1024
        if len(payloads) == 1:
            return httpx.Response(200, content=bedrock_fixture_tool_call(
                "get_company_profile", {"symbol": "DEMO"}, text="private draft") + bedrock_fixture_chunk(done=True))
        assert "Technology" in payload["messages"][-1]["content"]
        assert "synthetic" not in request.content.decode()
        return httpx.Response(200, content=bedrock_fixture_chunk("wrong sector") + bedrock_fixture_chunk(done=True))

    http = httpx.AsyncClient(base_url="http://fixture", transport=httpx.MockTransport(lookup))
    monkeypatch.setattr(financial_client, "http", http)
    try:
        mock_bedrock(monkeypatch, model, enable_tools=True)
        response = client.post(endpoint, json={"messages": MESSAGES}, headers={
            "X-Financial-Grant": "synthetic", "X-Request-ID": "a42e8970-c649-413d-99ab-f01a5a8b90f8"
        })
        assert response.status_code == 200 and len(calls) == 1
        assert "Technology" in response.text and "Software" in response.text
        assert "private draft" not in response.text and "wrong sector" not in response.text
        if endpoint.endswith("/stream"):
            assert [name for name, _ in sse_events(response)] == ["delta", "done"]
    finally:
        asyncio.run(http.aclose())


@pytest.mark.parametrize("rows,args,expected", [
    ([(2024, 80, "USD"), (2025, 100, "USD")], (80, 100), {"value": "25.0000"}),
    ([(2024, 80, "USD"), (2025, 100, "CAD")], (80, 100), {"error": "unverified_operands"}),
    ([(2024, 80, "USD"), (2025, 100, "USD")], (80, 110), {"error": "unverified_operands"}),
])
def test_calculator_uses_matching_ordered_financial_observations(rows, args, expected):
    metrics = GenerationMetrics("fixture", False, 0, 0)
    metrics.financial_evidence.append(statements(rows))
    _, result = asyncio.run(ToolService().execute({
        "name": "calculate_percentage_change", "args": dict(zip(("initial_value", "final_value"), args)),
        "id": "calc",
    }, set(), metrics))
    assert expected.items() <= result.items()
    if "value" in expected:
        assert [row["fiscalYear"] for row in result["evidence"]] == ["2024", "2025"]
        assert all(row["provider"] == "fixture" for row in result["evidence"])


def test_financial_client_bounds_response_handles_timeout_and_propagates_cancellation():
    async def exercise():
        pending = asyncio.Event()
        async def handler(request):
            match json.loads(request.content)["symbol"]:
                case "LARGE":
                    return httpx.Response(200, content=b"x" * 17_000)
                case "TIMEOUT":
                    raise httpx.ReadTimeout("synthetic")
                case "AUTH":
                    return httpx.Response(403, json={"error": "not_authorized"})
                case _:
                    pending.set()
                    await asyncio.Future()
        metrics = GenerationMetrics("fixture", False, 0, 0, financial_grant="synthetic")
        service = FinancialClient()
        async with httpx.AsyncClient(base_url="http://fixture", transport=httpx.MockTransport(handler)) as service.http:
            for symbol, expected in (("LARGE", "response_too_large"), ("TIMEOUT", "financial_timeout"),
                                     ("AUTH", "not_authorized")):
                assert await service.read("get_company_profile", {"symbol": symbol}, metrics) == {"error": expected}
            task = asyncio.create_task(service.read("get_company_profile", {"symbol": "WAIT"}, metrics))
            await pending.wait()
            task.cancel()
            with pytest.raises(asyncio.CancelledError):
                await task
    asyncio.run(exercise())


def test_operating_income_is_an_allowed_statement_metric():
    parsed = FinancialStatements(symbol="DEMO", period="annual", metric="operating_income")
    assert parsed.metric == "operating_income"


def test_fiscal_year_accepts_only_an_integer_or_its_four_digit_string():
    fields = {"symbol": "DEMO", "period": "annual", "metric": "revenue"}
    assert FinancialStatements(**fields, fiscal_year="2025").model_dump(by_alias=True)["fiscalYear"] == 2025
    for invalid in ("2025.0", "2e3", True, 2025.0, "1800"):
        with pytest.raises(ValueError):
            FinancialStatements(**fields, fiscal_year=invalid)


@pytest.mark.parametrize("routed", [False, True])
def test_statement_page_stream_keeps_fmp_attribution_and_typed_observation(client, monkeypatch, routed):
    async def lookup(request):
        assert request.url.path == "/internal/ai/financial/statements"
        assert json.loads(request.content)["fiscalYear"] == 2025
        return httpx.Response(200, json={**statements([(2025, 100, "USD")]), "provider": "FMP"})

    calls = []

    def model(request):
        payload = json.loads(request.content)
        assert "Financial Statements" in payload["messages"][0]["content"]
        calls.append(payload)
        if len(calls) == 1 and not routed:
            return httpx.Response(200, content=bedrock_fixture_tool_call("get_financial_statements", {
                "symbol": "DEMO", "exchange": "NASDAQ", "period": "annual", "metric": "revenue", "fiscal_year": 2025,
            }) + bedrock_fixture_chunk(done=True))
        assert payload["messages"][-1]["role"] == "tool"
        evidence = json.loads(payload["messages"][-1]["content"])
        assert evidence["sourceId"] == "fmp"
        assert evidence["originalPublisher"] is None
        assert evidence["data"]["symbol"] == "DEMO"
        assert evidence["data"]["listing"]["exchange"] == "NASDAQ"
        fact = evidence["data"]["facts"][0]
        assert fact["fiscalPeriod"] == "FY" and fact["fiscalYear"] == "2025"
        assert fact["value"] == "100" and fact["currency"] == "USD"
        assert fact["metric"] == "revenue" and fact["unit"] == "currency"
        assert fact["evidenceId"].startswith("fmp:")
        assert "sec.gov" not in json.dumps(evidence)
        return httpx.Response(200, content=bedrock_fixture_chunk("wrong number 500") + bedrock_fixture_chunk(done=True))

    http = httpx.AsyncClient(base_url="http://fixture", transport=httpx.MockTransport(lookup))
    monkeypatch.setattr(financial_client, "http", http)
    try:
        mock_bedrock(monkeypatch, model, enable_tools=True)
        question = "What was total revenue here in FY2025?" if routed else "Use the financial statements tool for this listing."
        response = client.post("/chat/stream", json={
            "messages": [{"role": "user", "content": question}],
            "platform_reference": {"section": "Financial Statements", "symbol": "DEMO"},
        }, headers={"X-Financial-Grant": "fixture-grant"})
        assert response.status_code == 200 and len(calls) == (0 if routed else 2)
        events = sse_events(response)
        assert [event for event, _ in events] == ["delta", "done"]
        assert "FY, 2025" in events[0][1]["text"]
        assert "100 USD" in events[0][1]["text"]
        assert "FMP · retrieved at" in events[0][1]["text"]
        assert "#sapio-cite-1" in events[0][1]["text"]
        citation = events[-1][1]["citations"][0]
        assert citation["sourceId"] == "fmp" and "url" not in citation
        assert citation["observations"][0]["reportingPeriod"] == "FY 2025"
        assert citation["observations"][0]["currency"] == "USD"
        assert "wrong number" not in response.text
    finally:
        asyncio.run(http.aclose())


def test_page_revenue_and_previous_year_are_fetched_separately_without_model(client, monkeypatch):
    queries = []

    async def lookup(request):
        query = json.loads(request.content)
        queries.append(query)
        assert query["symbol"] == "DEMO" and query["period"] == "annual" and query["metric"] == "revenue"
        year = query.get("fiscalYear", 2025)
        return httpx.Response(200, json={**statements([(year, 100 if year == 2025 else 80, "USD")]), "provider": "FMP"})

    def unexpected_model(_request):
        pytest.fail("A deterministic financial read should not invoke the model")

    http = httpx.AsyncClient(base_url="http://fixture", transport=httpx.MockTransport(lookup))
    monkeypatch.setattr(financial_client, "http", http)
    try:
        mock_bedrock(monkeypatch, unexpected_model, enable_tools=True)
        reference = {"section": "Financial Statements", "symbol": "DEMO"}
        headers = {"X-Financial-Grant": "fixture-grant"}
        messages = [{"role": "user", "content": "Quel est son chiffre d’affaires ?"}]
        initial = client.post("/chat", json={"messages": messages, "platform_reference": reference}, headers=headers)
        assert initial.status_code == 200 and "2025-12-31: 100 USD" in initial.json()["response"]
        messages.extend([{"role": "assistant", "content": initial.json()["response"]},
                         {"role": "user", "content": "Et l’année précédente ?"}])
        follow_up = client.post("/chat", json={"messages": messages, "platform_reference": reference}, headers=headers)
        assert follow_up.status_code == 200 and "2024-12-31: 80 USD" in follow_up.json()["response"]
        assert [query.get("fiscalYear") for query in queries] == [None, 2024]
    finally:
        asyncio.run(http.aclose())
