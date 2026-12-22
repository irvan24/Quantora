"""Bounded client for the three Spring financial reads."""

import asyncio
import json

import httpx

from app.core.config import settings
from app.services.financial_provenance import attach_financial_provenance

MAX_RESPONSE_BYTES = 16_384
OPERATIONS = {
    "search_company": "search",
    "get_company_profile": "profile",
    "get_financial_statements": "statements",
}
ERROR_CODES = {
    "not_authorized", "invalid_input", "invalid_period_or_metric", "not_found",
    "ambiguous_listing", "ambiguous_period", "rate_limited", "provider_unavailable",
}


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
        key = settings.sapio_financial_service_key
        if self.http is None or not metrics.learn_grant or key is None:
            return None
        headers = {"X-Request-ID": metrics.request_id, "X-Learn-Grant": metrics.learn_grant,
                   "X-Financial-Service-Key": key.get_secret_value()}
        try:
            async with asyncio.timeout(min(5, settings.financial_api_timeout_seconds)):
                async with self.http.stream("POST", "/internal/ai/learn/search", headers=headers,
                                            json={"query": query, "beginner": beginner}) as response:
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
        try:
            async with asyncio.timeout(settings.financial_api_timeout_seconds):
                async with self.http.stream("POST", f"/internal/ai/financial/{OPERATIONS[name]}",
                                            headers=headers, json=args) as response:
                    body = bytearray()
                    async for chunk in response.aiter_bytes(chunk_size=4096):
                        body.extend(chunk)
                        if len(body) > MAX_RESPONSE_BYTES:
                            return {"error": "response_too_large"}
                    result = json.loads(body)
                    if isinstance(result, dict):
                        if response.status_code == 200 and result.get("status") in {
                            "available", "not_found", "ambiguous_listing", "missing_metric", "stale_data"
                        } and {"data", "provider", "retrievedAt"} <= result.keys():
                            return attach_financial_provenance(result)
                        if response.is_error and result.get("error") in ERROR_CODES:
                            return {"error": result["error"]}
        except (TimeoutError, httpx.TimeoutException):
            return {"error": "financial_timeout"}
        except (httpx.HTTPError, ValueError):
            return {"error": "provider_unavailable"}
        return {"error": "invalid_financial_response"}


financial_client = FinancialClient()
