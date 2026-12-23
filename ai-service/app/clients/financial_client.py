"""Bounded client for authorized Spring financial, filing and Learn reads."""

import asyncio
import json
import re

import httpx

from app.core.config import settings
from app.services.financial_provenance import attach_financial_provenance

MAX_RESPONSE_BYTES = 16_384
FILING_MAX_RESPONSE_BYTES = 48_000
FILING_TIMEOUT_SECONDS = 30.0
OPERATIONS = {
    "search_company": "search",
    "inspect_filing": "filings",
    "get_company_profile": "profile",
    "get_financial_statements": "statements",
}
ERROR_CODES = {
    "not_authorized", "invalid_input", "invalid_period_or_metric", "not_found",
    "ambiguous_listing", "ambiguous_period", "rate_limited", "provider_unavailable",
}


def matches_statement(args, result):
    """Refuse a well-formed response about a different listing, period, metric or scale."""
    if result["status"] not in {"available", "missing_metric"}:
        return True
    data = result.get("data")
    if not isinstance(data, dict) or result["provider"] not in ("SEC_EDGAR", "FMP"):
        return False
    listing, facts = data.get("listing"), data.get("facts")
    if (data.get("symbol") != args["symbol"] or data.get("period") != args["period"]
            or not isinstance(listing, dict) or not isinstance(facts, list) or len(facts) > args.get("limit", 3)):
        return False
    if args.get("exchange") and str(listing.get("exchange")).casefold() != args["exchange"].casefold():
        return False
    for point in facts:
        if not isinstance(point, dict) or point.get("metric") != args["metric"]:
            return False
        if args.get("fiscalYear") and point.get("fiscalYear") != str(args["fiscalYear"]):
            return False
        if point.get("value") is not None and (
            point.get("status") != "available" or point.get("unit") != "currency" or point.get("scale") != 1
            or not re.fullmatch(r"-?\d{1,32}(?:\.\d{1,16})?", str(point["value"]))
            or not re.fullmatch(r"[A-Z]{3}", str(point.get("currency")))
            or point.get("fiscalPeriod") not in ({"FY"} if args["period"] == "annual" else {"Q1", "Q2", "Q3", "Q4"})
        ):
            return False
    return True


class FinancialClient:
    def __init__(self):
        self.http: httpx.AsyncClient | None = None

    async def open(self):
        if settings.financial_api_base_url:
            key = settings.sapio_financial_service_key
            if key is None or len(key.get_secret_value().encode()) < 32:
                raise RuntimeError("SAPIO_FINANCIAL_SERVICE_KEY must be configured for financial tools")
            self.http = httpx.AsyncClient(
                base_url=settings.financial_api_base_url,
                timeout=httpx.Timeout(settings.financial_api_timeout_seconds, connect=2.0),
                limits=httpx.Limits(max_connections=4, max_keepalive_connections=4),
                follow_redirects=False, trust_env=False,
            )

    async def close(self):
        if self.http is not None:
            await self.http.aclose()
            self.http = None

    async def search_learn(self, query, beginner, metrics):
        return await self._learn("search", {"query": query, "beginner": beginner}, metrics)

    async def read_learn(self, resource_id, metrics):
        return await self._learn("read", {"resourceId": resource_id}, metrics)

    async def _learn(self, operation, payload, metrics):
        key = settings.sapio_financial_service_key
        if self.http is None or not metrics.learn_grant or key is None:
            return None
        headers = {"X-Request-ID": metrics.request_id, "X-Learn-Grant": metrics.learn_grant,
                   "X-Financial-Service-Key": key.get_secret_value()}
        try:
            async with asyncio.timeout(min(5, settings.financial_api_timeout_seconds)):
                async with self.http.stream("POST", f"/internal/ai/learn/{operation}", headers=headers,
                                            json=payload) as response:
                    response.raise_for_status()
                    body = bytearray()
                    async for chunk in response.aiter_bytes(chunk_size=4096):
                        body.extend(chunk)
                        if len(body) > MAX_RESPONSE_BYTES:
                            return None
                    return json.loads(body)
        except (TimeoutError, httpx.HTTPError, ValueError):
            return None

    async def read(self, name, args, metrics):
        if self.http is None or not metrics.financial_grant:
            return {"error": "not_authorized"}
        metrics.financial_sequence += 1
        headers = {
            "X-Request-ID": metrics.request_id,
            "X-Financial-Grant": metrics.financial_grant,
            "X-Financial-Sequence": str(metrics.financial_sequence),
        }
        key = settings.sapio_financial_service_key
        if key is not None:
            headers["X-Financial-Service-Key"] = key.get_secret_value()
        filing = name == "inspect_filing"
        try:
            async with asyncio.timeout(
                FILING_TIMEOUT_SECONDS if filing else settings.financial_api_timeout_seconds
            ):
                async with self.http.stream("POST", f"/internal/ai/financial/{OPERATIONS[name]}",
                                            headers=headers, json=args) as response:
                    body = bytearray()
                    limit = FILING_MAX_RESPONSE_BYTES if filing else MAX_RESPONSE_BYTES
                    async for chunk in response.aiter_bytes(chunk_size=4096):
                        body.extend(chunk)
                        if len(body) > limit:
                            return {"error": "response_too_large"}
                    result = json.loads(body)
                    if isinstance(result, dict):
                        if response.status_code == 200 and result.get("status") in {
                            "available", "not_found", "ambiguous_listing", "missing_metric", "stale_data"
                        } and {"data", "provider", "retrievedAt"} <= result.keys():
                            if name == "inspect_filing":
                                return result
                            if name == "get_financial_statements" and not matches_statement(args, result):
                                return {"error": "invalid_financial_response"}
                            return attach_financial_provenance(result)
                        if response.is_error and result.get("error") in ERROR_CODES:
                            return {"error": result["error"]}
        except (TimeoutError, httpx.TimeoutException):
            return {"error": "financial_timeout"}
        except (httpx.HTTPError, ValueError):
            return {"error": "provider_unavailable"}
        return {"error": "invalid_financial_response"}


financial_client = FinancialClient()
