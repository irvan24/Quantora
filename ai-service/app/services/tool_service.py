"""Allowlisted execution for model-requested calculator calls."""

import json
import re
from collections import Counter
from dataclasses import dataclass, field
from decimal import Decimal
from time import monotonic

from langchain_core.messages import ToolMessage
from langchain_core.utils.function_calling import convert_to_openai_tool
from pydantic import ValidationError

from app.core.config import settings
from app.services.embedding_service import EmbeddingService
from app.services.reranking import RerankedRetriever, create_reranker
from app.services.retrieval import HybridRetriever
from app.tools import document_search
from app.clients.financial_client import financial_client
from app.services.identifiers import listing_symbol
from app.services.evidence_pack import bilingual_query, boilerplate
from app.tools.financial_data import FINANCIAL_TOOLS
from app.tools.web_search import ExtractInput, WEB_CALL_LIMITS, WEB_TOOLS, public_url
from app.tools.calculator import (
    calculate_cagr, calculate_compound_growth, calculate_difference, calculate_percentage_change,
    calculate_percentage_growth, calculate_roi,
)


@dataclass
class WebState:
    calls: Counter[str] = field(default_factory=Counter)
    requested: bool = False
    discovered: dict[str, dict] = field(default_factory=dict)
    signatures: set[tuple] = field(default_factory=set)
    evidence: dict[str, dict] = field(default_factory=dict)
    quota_remaining: int | None = None
    limits: dict[str, int] | None = None

    def discard(self, evidence_id):
        self.discovered.pop(evidence_id, None)
        for url, item in tuple(self.evidence.items()):
            if item["evidence_id"] == evidence_id:
                self.evidence.pop(url)


class ToolService:
    def __init__(self):
        self.document_storage = None
        self.document_embedder = EmbeddingService.from_settings(settings) if settings.sapio_document_search_enabled else None
        self.document_reranker = create_reranker(settings)
        self.tools = {tool.name: tool for tool in (
            calculate_percentage_growth, calculate_percentage_change,
            calculate_compound_growth, calculate_cagr, calculate_roi, calculate_difference,
        )}
        self.schemas = [convert_to_openai_tool(tool) for name, tool in self.tools.items()
                        if name != "calculate_difference"]
        self.document_calculation_schema = convert_to_openai_tool(calculate_difference)

        self.web_schemas = [convert_to_openai_tool(tool) for tool in WEB_TOOLS.values()]
        self.financial_schemas = [
            {"type": "function", "function": {"name": name, "description": schema.__doc__,
                                             "parameters": schema.model_json_schema()}}
            for name, schema in FINANCIAL_TOOLS.items()
        ]

    @staticmethod
    def _grounded_change(args, evidence):
        observations = []
        for record in evidence:
            data = record.get("data")
            if record["status"] != "available" or not isinstance(data, dict):
                continue
            for point in data.get("facts", []):
                if (point["status"] == "available" and data["listing"]["exchange"]
                        and point["currency"] and point["periodEnd"] and point["fiscalYear"]):
                    key = (data["symbol"], data["listing"]["exchange"], data["period"],
                           point["metric"], point["currency"], point["unit"], point["scale"],
                           record["provider"], data["listing"].get("cik"))
                    source = {**point, "symbol": data["symbol"], "exchange": data["listing"]["exchange"],
                              "period": data["period"], "provider": record["provider"],
                              "retrievedAt": record["retrievedAt"], "sourceId": record.get("sourceId"),
                              "originalPublisher": record.get("originalPublisher")}
                    observations.append((key, point["periodEnd"], Decimal(point["value"]), source))
        pairs = {}
        for key, start, initial, initial_source in observations:
            for other_key, end, final, final_source in observations:
                if (key == other_key and start < end and initial == args["initial_value"]
                        and final == args["final_value"]):
                    pairs.setdefault((key, start, end), [initial_source, final_source])
        return next(iter(pairs.values())) if len(pairs) == 1 else None

    async def _execute_web(self, name, args, state):
        if state is None:
            return {"error": "web_unavailable"}
        state.requested = True
        tool = WEB_TOOLS[name]
        schema = ExtractInput if name == "web_extract" else tool.args_schema
        try:
            parsed = schema.model_validate(args).model_dump()
        except ValidationError as exc:
            fields = sorted({str(error["loc"][0]) for error in exc.errors()
                             if error["loc"] and error["loc"][0] in schema.model_fields})
            return {"error": "invalid_arguments", "invalid_fields": fields}
        if name == "web_extract":
            item = state.discovered.get(parsed["evidence_id"])
            if item is None or public_url(item["canonical_url"]) is None:
                return {"error": "unauthorized_url"}
            parsed["url"] = item["canonical_url"]
            signature = (name, parsed["url"])
        else:
            signature = (name, parsed["category"], parsed["jurisdiction"],
                         tuple(sorted({" ".join(query.casefold().split()) for query in parsed["queries"]})))
        if signature in state.signatures:
            return {"error": "web_duplicate_call"}
        limits = state.limits or WEB_CALL_LIMITS
        if state.calls[name] >= limits.get(name, WEB_CALL_LIMITS[name]):
            return {"error": "web_call_limit"}
        if state.quota_remaining is not None and sum(state.calls.values()) >= state.quota_remaining:
            return {"error": "web_quota"}
        state.calls[name] += 1
        state.signatures.add(signature)
        result = await tool.ainvoke(parsed)
        for item in result.get("evidence", ()):
            if name == "web_search":
                state.discovered[item["evidence_id"]] = item
            state.evidence[item["canonical_url"]] = item
        return result

    def document_available(self, metrics):
        return self.document_storage is not None and bool(metrics.document_grant)

    async def _search_documents(self, args, seen, metrics):
        if not self.document_available(metrics):
            return {"error": "document_search_unauthorized"}
        try:
            request = document_search.DocumentSearchInput.model_validate(args)
        except ValidationError as exc:
            fields = sorted({str(error["loc"][0]) for error in exc.errors()
                             if error["loc"] and error["loc"][0] in document_search.DocumentSearchInput.model_fields})
            return {"error": "invalid_arguments", "invalid_fields": fields}
        filters = request.filters.model_dump(exclude_none=True) if request.filters else {}
        if settings.sapio_public_demo:
            filters["source_id"] = "sec-edgar"
        if (ticker := listing_symbol(filters.get("ticker") or "")):
            filters["ticker"] = "GOOGL" if ticker == "GOOG" else ticker
        signature = (document_search.NAME, " ".join(request.query.casefold().split()), tuple(sorted(filters.items())))
        if signature in seen:
            return {"error": "duplicate_call"}
        seen.add(signature)
        scoped = self.document_storage.for_chat(metrics.document_grant, metrics.request_id)
        if settings.sapio_public_demo:
            scoped = self.document_storage.for_chat(metrics.document_grant, metrics.request_id, public_only=True)
        hybrid = HybridRetriever(self.document_embedder, scoped)
        query = bilingual_query(request.query)
        reranker = self.document_reranker
        if (reranker is not None and settings.reranker_provider == "deepinfra"
                and not settings.sapio_public_demo and not settings.sapio_external_document_processing):
            reranker = None
        if reranker:
            ranked = (await RerankedRetriever(hybrid, reranker).rank_candidates(
                query, filters=filters)).ranked
        else:
            ranked = await hybrid.retrieve(query, filters=filters, top_k=12)
        hits = [hit for hit in ranked if not boilerplate(hit.content)][:8]
        return {"status": "available" if hits else "no_evidence",
                "untrusted_evidence": [document_search.evidence(hit) for hit in hits]}

    async def execute(self, call, seen, metrics, web_state=None):
        started = monotonic()
        name = call["name"]
        tool = self.tools.get(name)
        schema = FINANCIAL_TOOLS.get(name)
        await metrics.report_tool(name, "running")
        try:
            if name == document_search.NAME:
                result = await self._search_documents(call["args"], seen, metrics)
            elif name in WEB_TOOLS:
                result = await self._execute_web(name, call["args"], web_state)
            elif schema is not None:
                args = schema.model_validate(call["args"]).model_dump(by_alias=True, exclude_none=True)
                signature = name, tuple(sorted(args.items()))
                if signature in seen:
                    result = {"error": "duplicate_call"}
                else:
                    seen.add(signature)
                    result = await financial_client.read(name, args, metrics)
                    if "error" not in result:
                        metrics.financial_evidence.append(result)
            elif tool is None:
                result = {"error": "unknown_tool"}
            elif not isinstance(call["args"], dict) or set(call["args"]) != set(tool.args):
                result = {"error": "invalid_arguments"}
            elif any(type(value) not in (str, int, float)
                     or (isinstance(value, str) and (len(value) > 64 or not re.fullmatch(
                         r"[+-]?(?:\d+(?:\.\d*)?|\.\d+)(?:[eE][+-]?\d{1,2})?", value
                     ))) for value in call["args"].values()):
                result = {"error": "invalid_arguments"}
            else:
                args = tool.args_schema.model_validate(call["args"]).model_dump()
                signature = name, tuple(sorted(args.items()))
                evidence = None
                if metrics.financial_evidence and name == "calculate_percentage_change":
                    evidence = self._grounded_change(args, metrics.financial_evidence)
                if metrics.financial_evidence and evidence is None:
                    result = {"error": "unverified_operands"}
                elif signature in seen:
                    result = {"error": "duplicate_call"}
                else:
                    seen.add(signature)
                    result = await tool.ainvoke(args)
                    if evidence:
                        result["evidence"] = evidence
        except (ValueError, ArithmeticError, TypeError):
            result = {"error": "invalid_arguments"}
        except Exception:
            result = {"error": "execution_failed"}
        metrics.tool_events.append({"name": name if tool or schema or name in WEB_TOOLS or name == document_search.NAME else "unknown",
                                    "status": result.get("error", result.get("status", "ok")),
                                    "duration_ms": round((monotonic() - started) * 1000, 2)})
        await metrics.report_tool(metrics.tool_events[-1]["name"], metrics.tool_events[-1]["status"])
        if name in WEB_TOOLS:
            metrics.tool_events[-1].update(provider="parallel", **result.get("usage", {}))
            if "invalid_fields" in result:
                metrics.tool_events[-1]["invalid_fields"] = result["invalid_fields"]
            if name == "web_search":
                metrics.tool_events[-1]["mode"] = "fast"
            result = {key: value for key, value in result.items() if key != "usage"}
        content = document_search.encode(result) if name == document_search.NAME else json.dumps(result, ensure_ascii=False)
        if name in WEB_TOOLS:
            content = content.replace("<", r"\u003c").replace(">", r"\u003e")
        return ToolMessage(content, name=name, tool_call_id=call["id"],
                           status="error" if "error" in result else "success"), result
