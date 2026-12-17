import asyncio
import json
import re
from collections.abc import AsyncGenerator, Iterator
from contextlib import aclosing, asynccontextmanager, contextmanager
from contextvars import ContextVar
from decimal import Decimal, InvalidOperation

import httpx
from langchain_ollama import ChatOllama
from langchain_core.messages import AIMessage
from langchain_core.prompts import ChatPromptTemplate, MessagesPlaceholder
from langchain_core.runnables import RunnableLambda

from app.core.config import settings
from app.core.telemetry import GenerationMetrics
from app.prompts.chats import FINANCIAL_TOOL_PROMPT, SYSTEM_PROMPT, TOOL_USAGE_PROMPT
from app.schemas.chat import ChatMessage
from app.services.context_service import ContextService
from app.services.tool_service import ToolService, WebState
from app.services.evidence_routing import MACRO, route_evidence
from app.services.citations import (
    ALIAS_REFERENCE, CITATION_PROMPT, EVIDENCE_PROMPT, document_metadata, financial_metadata,
    publish_citations, validate_web_text, web_metadata,
)
from app.tools import document_search
from app.tools.web_search import WEB_PROMPT, WEB_TOOLS, parallel_provider
from app.clients.financial_client import OPERATIONS, financial_client


class OllamaUnavailableError(Exception):
    pass


class GenerationTimeoutError(Exception):
    pass


_stream_response: ContextVar[list[httpx.Response] | None] = ContextVar("ollama_stream_response", default=None)


async def _capture_response(response: httpx.Response):
    responses = _stream_response.get()
    if responses is not None:
        responses.append(response)


@asynccontextmanager
async def _close_upstream_on_exit():
    # LangChain may be suspended after a yield when the downstream queue is full.
    # Close its actual HTTP response even if nested iterators have yet to unwind.
    responses: list[httpx.Response] = []
    token = _stream_response.set(responses)
    try:
        yield
    finally:
        _stream_response.reset(token)
        for response in responses:
            await response.aclose()


def _grounded_document_calculation(call, passages, question):
    relative = bool(re.search(r"\b(?:percentage change|percent increase|percent decrease|variation en pourcentage)\b", question, re.I))
    operation = "calculate_percentage_change" if relative else "calculate_difference"
    args = call.get("args")
    if call["name"] != operation or not isinstance(args, dict) or set(args) != {"initial_value", "final_value"}:
        return False
    values = set()
    for passage in passages:
        for numeral in re.findall(r"(?<![\w.,])[−+-]?(?:\d{1,3}(?:,\d{3})+|\d+)(?:\.\d+)?", passage):
            values.add(Decimal(numeral.replace(",", "").replace("−", "-")))
    try:
        if any(type(value) not in (str, int, float) or len(str(value)) > 32 for value in args.values()):
            return False
        operands = [Decimal(str(value)) for value in args.values()]
        return all(value.is_finite() and value in values for value in operands)
    except InvalidOperation:
        return False


class ChatService:

    def __init__(self, *, reasoning: bool = False, enable_tools: bool = False):
        self.context = ContextService(settings)
        self.timeout_seconds = settings.llm_timeout_seconds
        self.stream_max_seconds = settings.llm_stream_max_seconds
        self.llm = ChatOllama(
            model=settings.llm_model,
            temperature=settings.llm_temperature,
            base_url=settings.ollama_base_url,
            num_ctx=settings.llm_context_window,
            num_predict=settings.llm_max_output_tokens,
            reasoning=reasoning,
            async_client_kwargs={"event_hooks": {"response": [_capture_response]}},
        )
        # Initialiser le prompt
        self.prompt = ChatPromptTemplate.from_messages([
            ("system", SYSTEM_PROMPT + "{platform_reference}"),
            MessagesPlaceholder("history"),
        ])
        self.chain = self.prompt | self.llm
        self.tools = ToolService() if enable_tools else None
        if self.tools:
            self.tool_chain = ChatPromptTemplate.from_messages([
                ("system", SYSTEM_PROMPT + TOOL_USAGE_PROMPT + "{platform_reference}"),
                MessagesPlaceholder("history"),
            ]) | self.llm.bind_tools(self.tools.schemas)
            self.financial_chain = ChatPromptTemplate.from_messages([
                ("system", SYSTEM_PROMPT + TOOL_USAGE_PROMPT + FINANCIAL_TOOL_PROMPT + "{platform_reference}"),
                MessagesPlaceholder("history"),
            ]) | self.llm.bind_tools(self.tools.schemas + self.tools.financial_schemas)
            self.tool_workflow = RunnableLambda(self._tool_response, name="calculator_chat")

    @staticmethod
    def _format_history(messages: list[ChatMessage]) -> dict[str, list[tuple[str, str]]]:
        return {
            "history": [
                ("human" if message.role == "user" else "ai", message.content)
                for message in messages
            ]
        }

    async def _prepare_history(self, messages: list[ChatMessage], metrics: GenerationMetrics):
        prepared = await asyncio.to_thread(self.context.prepare, messages, reasoning=self.llm.reasoning,
                                           system_suffix=metrics.platform_reference)
        metrics.estimated_prompt_tokens = prepared.estimated_prompt_tokens
        metrics.selected_messages = len(prepared.messages)
        return {**self._format_history(prepared.messages), "platform_reference": metrics.platform_reference}

    async def _tool_response(self, request):
        messages, metrics = request
        last_user = next((message.content for message in reversed(messages) if message.role == "user"), "")
        french = bool(re.search(r"\b(?:je|quel|quelle|combien|calcule|calculez|hausse|évolution|chiffre|cotation)\b",
                                last_user, re.I))
        route = route_evidence(messages, symbol=metrics.platform_symbol)
        metrics.evidence_route = route.kind
        if route.kind == "advice":
            return [("Je ne peux pas recommander une décision d’investissement. Je peux expliquer des critères de comparaison objectifs."
                     if french else "I can’t recommend an investment decision. I can explain objective comparison criteria.")]

        clarification = ("Pouvez-vous préciser les chiffres et le calcul attendu ?"
                         if french else "Could you clarify the figures and the calculation you want?")
        tools = self.tools
        assert tools is not None
        financial = bool(metrics.financial_grant and financial_client.http is not None)
        chain = self.financial_chain if financial else self.tool_chain
        schemas = tools.schemas + tools.financial_schemas if financial else tools.schemas
        instructions = TOOL_USAGE_PROMPT + (FINANCIAL_TOOL_PROMPT if financial else "")
        web_state = WebState() if settings.parallel_web_enabled and parallel_provider.client is not None else None
        documents_enabled = tools.document_available(metrics)
        needs_document = route.kind in {"document", "research_calculation"}
        needs_calculation = route.kind in {"calculation", "research_calculation"}
        unavailable = ("Je ne dispose pas de preuves vérifiées suffisantes pour répondre."
                       if french else "I don’t have enough verified evidence to answer.")
        if route.kind == "clarify":
            return ["De quelle entreprise ou cotation s’agit-il ?" if french else
                    "Which company or listing do you mean?"]
        initial_calls = []
        if needs_document and not documents_enabled:
            private_scope = re.search(r"\b(?:indexed|private|internal|indexé|privé)\b", route.query, re.I)
            if web_state is None or private_scope:
                return [unavailable]
            # Keep the existing public research path when no private grant is available.
            needs_document = False
            initial_calls = [{"name": "web_search", "id": "required-public-document",
                              "args": {"objective": route.query[:240], "queries": [route.query[:240]],
                                       "category": "company_financial_statements"}}]
        if needs_document:
            if len(route.query) > 1000:
                return [unavailable]
            if len(route.tickers) > 3:
                return ["Précisez jusqu’à trois sociétés." if french else "Please specify up to three companies."]
            initial_calls = [
                {"name": document_search.NAME, "id": f"required-document-{i}",
                 "args": {"query": route.query, **({"filters": {"ticker": ticker}} if ticker else {})}}
                for i, ticker in enumerate(route.tickers or (None,), 1)
            ]
        elif route.operands:
            start_value, end_value = route.operands
            initial_calls = [{"name": "calculate_percentage_change", "id": "required-calculator",
                              "args": {"initial_value": start_value, "final_value": end_value}}]
        elif route.kind == "financial":
            if not financial:
                return [unavailable]
            initial_calls = [{"name": "get_financial_statements", "id": "required-financial",
                              "args": {"symbol": route.tickers[0], "metric": route.metric, "fiscal_year": route.year,
                                       "period": "quarterly" if route.quarterly else "annual"}}]
        elif route.kind in {"current", "market"}:
            if web_state is None or route.kind == "market":
                return [unavailable]
            initial_calls = [{"name": "web_search", "id": "required-current",
                              "args": {"objective": route.query[:240], "queries": [route.query[:240]],
                                       "category": "macroeconomics" if MACRO.search(route.query) else "company_disclosures"}}]
        if documents_enabled:
            instructions += document_search.PROMPT
            schemas = schemas + [document_search.SCHEMA]
            if route.kind == "research_calculation":
                schemas += [tools.document_calculation_schema]
        if web_state is not None:
            instructions += WEB_PROMPT + CITATION_PROMPT
            schemas = schemas + tools.web_schemas
        elif documents_enabled:
            instructions += EVIDENCE_PROMPT
        if documents_enabled or web_state is not None:
            chain = ChatPromptTemplate.from_messages([
                ("system", SYSTEM_PROMPT + instructions + "{platform_reference}"),
                MessagesPlaceholder("history"),
            ]) | self.llm.bind_tools(schemas)
        # Ollama's Qwen template embeds function JSON plus a Tools preamble. Reserve
        # extra space for Go JSON formatting and template wrappers on every round.
        await asyncio.to_thread(lambda: self.context.tokenizer)
        tokens = self.context.count_tokens

        reserved = tokens(instructions + json.dumps(schemas, ensure_ascii=True)) + 256
        prepared = await asyncio.to_thread(self.context.prepare, messages, reasoning=self.llm.reasoning,
                                           reserved_tokens=reserved, system_suffix=metrics.platform_reference)
        history = self._format_history(prepared.messages)["history"]
        base_tokens = prepared.estimated_prompt_tokens + reserved
        metrics.selected_messages = len(prepared.messages)
        seen = set()
        results = []
        calls_made = 0
        rounds = 0
        valid_batch = True
        financial_results = []
        web_tokens = 0
        document_tokens = 0
        packed_documents = []
        searched_documents = False
        insufficient_documents = ("Aucun passage exploitable n’a été trouvé." if french
                                  else "No usable document passages were found.")
        evidence_summary = ""
        exposed_evidence: dict[str, dict] = {}
        aliases: dict[str, str] = {}
        if web_state is not None or documents_enabled:
            metrics.citation_stats["instruction_tokens"] = tokens(
                CITATION_PROMPT if web_state is not None else EVIDENCE_PROMPT
            )
        while True:
            fragments = []
            if initial_calls:
                calls, initial_calls = initial_calls, []
            else:
                metrics.estimated_prompt_tokens = base_tokens
                metrics.inference_rounds += 1
                response = None
                async with _close_upstream_on_exit(), aclosing(chain.astream({
                    "history": history, "platform_reference": metrics.platform_reference,
                })) as stream:
                    async for chunk in stream:
                        response = chunk if response is None else response + chunk
                        if chunk.text:
                            fragments.append(chunk.text)
                if response is None:
                    break
                metrics.provider(response.response_metadata)
                base_tokens = max(base_tokens, metrics.prompt_tokens or 0)
                calls = response.tool_calls
                if response.invalid_tool_calls:
                    metrics.tool_limit = "malformed_call"
                    valid_batch = False
                    break
            if (not calls and web_state is not None and not web_state.calls["web_extract"]
                    and re.search(r"\b10[- ]?K\b", last_user, re.I)
                    and re.search(r"\b(?:risk factors|facteurs de risque|item 1a)\b", last_user, re.I)):
                primary = [item for item in web_state.discovered.values()
                           if item.get("document_type") == "sec_filing_document"]
                if len(primary) == 1 and not (financial_results or results):
                    calls = [{"name": "web_extract", "id": "filing-risk-extract", "args": {
                        "evidence_id": primary[0]["evidence_id"],
                        "objective": "Extract a complete risk disclosure from the filing's Item 1A Risk Factors section.",
                    }}]
            if not calls:
                text = "".join(fragments)
                if needs_document:
                    if not exposed_evidence or (needs_calculation and not results):
                        return [unavailable]
                    return [self._render_web(exposed_evidence, aliases, french, metrics, text)]
                if needs_calculation and not results and not (text.strip().endswith("?") and not re.search(r"\d", text)):
                    return [clarification]
                if results or financial_results:
                    evidence_summary = text
                    break
                if searched_documents or (web_state is not None and web_state.requested):
                    if searched_documents and not exposed_evidence and not (web_state and web_state.requested):
                        return [insufficient_documents]
                    return [self._render_web(exposed_evidence, aliases, french, metrics, text)]
                if text.strip() and not ALIAS_REFERENCE.search(text) and not re.search(r"</?(?:think|tool_call|tool_response)\b|\[\[cite:|#sapio-cite-", text, re.I):
                    return fragments
                break
            if rounds >= settings.llm_max_tool_rounds or calls_made + len(calls) > settings.llm_max_tool_calls:
                metrics.tool_limit = "execution_budget"
                break
            ids = [call.get("id") for call in calls]
            if any(not identifier for identifier in ids) or len(set(ids)) != len(ids):
                metrics.tool_limit = "malformed_call"
                valid_batch = False
                break
            rounds += 1
            calls_made += len(calls)
            valid_batch = True
            history.append(AIMessage(content="", tool_calls=calls))
            base_tokens += tokens(json.dumps(calls, ensure_ascii=True)) + 128
            if (web_state is not None or documents_enabled) and base_tokens > self.context.prompt_budget:
                metrics.tool_limit = "context_budget"
                break
            for call in calls:
                if needs_document and call["name"] != document_search.NAME and (
                    not needs_calculation or not _grounded_document_calculation(call, packed_documents, last_user)
                ):
                    valid_batch = False
                    break
                if call["name"] in WEB_TOOLS:
                    reply, web_result = await tools.execute(call, seen, metrics, web_state)
                    if web_state is None:
                        valid_batch = False
                        break
                    remaining = self.context.remaining_evidence_tokens(base_tokens, web_tokens, overhead=128)
                    candidates = web_result.get("evidence", [])
                    metrics.citation_stats["retrieved"] = metrics.citation_stats.get("retrieved", 0) + len(candidates)
                    eligible = [item for item in candidates if web_metadata(item)
                                and (not item.get("parent_evidence_id") or item["parent_evidence_id"] in exposed_evidence)]
                    eligible = eligible[:15 - len(aliases)]
                    compact = [{"cite": f"E{index}", **{key: item[key] for key in ("evidence_id", "title",
                                "publication_date", "excerpts", "document_type") if key in item}}
                               for index, item in enumerate(eligible, start=len(aliases) + 1)]
                    def render_web(entries):
                        status = "available" if entries else web_result.get("error", "no_evidence")
                        payload = {"status": status, "evidence": entries}
                        if "invalid_fields" in web_result:
                            payload["invalid_fields"] = web_result["invalid_fields"]
                        return document_search.encode(payload)

                    fitted = self.context.fit_ranked_evidence(compact, render_web, remaining=remaining)
                    visible = fitted[1] if fitted else 0
                    for item in candidates:
                        if item not in eligible[:visible]:
                            web_state.discard(item["evidence_id"])
                    for item, entry in zip(eligible[:visible], compact[:visible], strict=True):
                        exposed_evidence[item["evidence_id"]] = web_metadata(item)
                        aliases[entry["cite"]] = item["evidence_id"]
                    metrics.citation_stats["in_context"] = len(exposed_evidence)
                    if fitted is None:
                        base_tokens = self.context.prompt_budget + 1
                        break
                    reply.content, _, evidence_tokens = fitted
                    history.append(reply)
                    metrics.tool_events[-1]["evidence_tokens"] = evidence_tokens
                    web_tokens += evidence_tokens
                    base_tokens += evidence_tokens + 128
                    if base_tokens > self.context.prompt_budget:
                        break
                    continue
                if call["name"] == document_search.NAME:
                    if not documents_enabled:
                        valid_batch = False
                        break
                    searched_documents = True
                    remaining = self.context.remaining_evidence_tokens(base_tokens, document_tokens, overhead=128)
                    if len(route.tickers) > 1:
                        remaining = min(remaining, 1800 // len(route.tickers))
                    if remaining <= 0:
                        metrics.tool_limit = "context_budget"
                        valid_batch = False
                        break
                    reply, result = await tools.execute(call, seen, metrics)
                    raw_entries = result.get("untrusted_evidence", [])
                    if "untrusted_evidence" in result:
                        eligible = [(item, metadata) for item in raw_entries
                                    if item["evidence_id"] not in exposed_evidence
                                    and (metadata := document_metadata(item)) is not None][:15 - len(aliases)]
                        entries = [{"cite": f"E{index}", **item}
                                   for index, (item, _) in enumerate(eligible, start=len(aliases) + 1)]

                        def render_documents(kept):
                            return document_search.encode({
                                "status": ("available" if kept else "context_budget" if eligible
                                           else "already_in_context" if raw_entries and all(
                                               item["evidence_id"] in exposed_evidence for item in raw_entries
                                           ) else "no_evidence"),
                                "untrusted_evidence": kept,
                            })

                        fitted = document_search.fit_context(self.context, entries, render_documents, remaining=remaining)
                        if fitted is None:
                            metrics.tool_limit = "context_budget"
                            valid_batch = False
                            break
                        reply.content, visible, evidence_tokens = fitted
                        packed_documents.extend(item["content"] for item in json.loads(reply.content)["untrusted_evidence"])
                        for entry, (_, metadata) in zip(entries[:visible], eligible[:visible], strict=True):
                            exposed_evidence[entry["evidence_id"]] = metadata
                            aliases[entry["cite"]] = entry["evidence_id"]
                        metrics.citation_stats["in_context"] = len(exposed_evidence)
                    else:
                        evidence_tokens = tokens(reply.content)
                        if evidence_tokens > remaining:
                            metrics.tool_limit = "context_budget"
                            valid_batch = False
                            break
                    history.append(reply)
                    document_tokens += evidence_tokens
                    base_tokens += evidence_tokens + 128
                    metrics.tool_events[-1]["evidence_tokens"] = evidence_tokens
                    continue
                if call["name"] in OPERATIONS and not financial:
                    valid_batch = False
                    break
                reply, result = await tools.execute(call, seen, metrics)
                if call["name"] in OPERATIONS:
                    if not financial_results:
                        results.clear()
                    financial_results.append(result)
                    if result.get("status") == "ambiguous_listing" or result.get("error") == "ambiguous_listing":
                        valid_batch = False
                history.append(reply)
                base_tokens += tokens(reply.content) + 128
                if result.get("error") == "duplicate_call":
                    metrics.tool_limit = "duplicate_call"
                elif "error" in result:
                    valid_batch = False
                elif call["name"] not in OPERATIONS:
                    results.append((call["name"], result))
                if not valid_batch:
                    break
            if needs_document and searched_documents and not exposed_evidence:
                return [unavailable]
            if route.operands and results and valid_batch:
                break
            if not valid_batch or metrics.tool_limit == "duplicate_call":
                break
            if base_tokens > self.context.prompt_budget:
                metrics.tool_limit = "context_budget"
                break
        if needs_document:
            return [unavailable]
        if financial_results:
            evidence = financial_metadata(financial_results, results if valid_batch else [])
            facts = self._render_financial(financial_results, french, evidence)
            calculation = self._render_results(results, french, evidence) if results and valid_batch else ""
            web = self._validated_web(exposed_evidence, aliases, french, metrics, evidence_summary) if searched_documents or (web_state and web_state.requested) else ""
            text = "\n\n".join(filter(None, (facts, calculation, web)))
            return [publish_citations(text, {**evidence, **exposed_evidence}, metrics)]
        if results and valid_batch:
            calculation = self._render_results(results, french)
            web = self._validated_web(exposed_evidence, aliases, french, metrics, evidence_summary) if searched_documents or (web_state and web_state.requested) else ""
            return [publish_citations("\n\n".join(filter(None, (calculation, web))), exposed_evidence, metrics)]
        if web_state is not None and web_state.requested:
            return [self._render_web(exposed_evidence, aliases, french, metrics)]
        if searched_documents:
            return [insufficient_documents]
        return [clarification]

    @staticmethod
    def _validated_web(evidence, aliases, french, metrics, text):
        return validate_web_text(text.strip(), evidence, metrics, aliases) or (
            "Je n’ai pas pu vérifier une réponse à partir des sources disponibles."
            if french else "I couldn't verify an answer from the available sources.")

    @classmethod
    def _render_web(cls, evidence, aliases, french, metrics, text=""):
        return publish_citations(cls._validated_web(evidence, aliases, french, metrics, text), evidence, metrics)

    @staticmethod
    def _render_financial(records, french, evidence=None):
        lines = []
        for record in records:
            status = record.get("error", record.get("status"))
            if status == "ambiguous_listing":
                candidates = record.get("data", [])
                lines.append("Précisez la cotation souhaitée." if french else "Please specify the intended listing.")
            else:
                candidates = record.get("data", []) if status in {"available", "missing_metric"} else []
            if isinstance(candidates, list):
                lines.extend(" · ".join(str(row[key]) for key in ("name", "symbol", "exchange", "currency") if row.get(key))
                             for row in candidates)
            if isinstance(candidates, dict) and "facts" in candidates:
                for point in candidates["facts"]:
                    value = point["value"] if point["value"] is not None else ("indisponible" if french else "unavailable")
                    currency = point["currency"] or ("devise inconnue" if french else "currency unknown")
                    evidence_id = point.get("evidenceId")
                    marker = f" [[cite:{evidence_id}]]" if evidence_id in (evidence or {}) else ""
                    lines.append(f'{candidates["symbol"]} — {point["metric"]}, {point["fiscalPeriod"]}, '
                                 f'{point["fiscalYear"] or ""} {point["periodEnd"] or ""}: {value} {currency}{marker}')
            elif isinstance(candidates, dict):
                lines.append(" · ".join(str(candidates[key]) for key in
                                        ("name", "symbol", "exchange", "currency", "sector", "industry")
                                        if candidates.get(key)))
            if status not in {"available", "ambiguous_listing"}:
                lines.append(f'{"Données indisponibles" if french else "Data unavailable"} ({status}).')
            if status in {"available", "ambiguous_listing"} and record.get("provider"):
                attribution = record["provider"]
                if record.get("retrievedAt"):
                    label = "récupéré le" if french else "retrieved at"
                    attribution += f' · {label} {record["retrievedAt"]}'
                lines.append(attribution)
        return "\n".join(lines)

    @staticmethod
    def _render_results(results, french, evidence=None):
        labels = {
            "calculate_difference": ("Écart absolu", "Absolute difference"),
            "calculate_percentage_growth": ("Montant final", "Final amount"),
            "calculate_percentage_change": ("Variation totale", "Total change"),
            "calculate_compound_growth": ("Montant composé", "Compounded amount"),
            "calculate_cagr": ("Taux de croissance annuel composé", "Compound annual growth rate"),
            "calculate_roi": ("Rendement total net", "Total net return"),
        }
        lines = []
        for name, result in results:
            value = result["value"].replace(".", ",") if french else result["value"]
            unit = " %" if result["unit"] == "%" else (" (unité de départ)" if french else " (original unit)")
            markers = "".join(f' [[cite:{point["evidenceId"]}]]' for point in result.get("evidence", [])
                              if point.get("evidenceId") in (evidence or {}))
            lines.append(f"{labels[name][0 if french else 1]}: {value}{unit}{markers}")
        return "\n".join(lines)

    @staticmethod
    @contextmanager
    def _translate_ollama_errors() -> Iterator[None]:
        try:
            yield
        except (TimeoutError, httpx.TimeoutException):
            raise GenerationTimeoutError from None
        except (ConnectionError, httpx.NetworkError, httpx.ProxyError, httpx.RemoteProtocolError):
            raise OllamaUnavailableError from None

    async def generate_response(self, messages: list[ChatMessage], metrics: GenerationMetrics) -> str:
        with self._translate_ollama_errors():
            async with asyncio.timeout(self.timeout_seconds):
                if self.tools:
                    return "".join(await self.tool_workflow.ainvoke((messages, metrics)))
                history = await self._prepare_history(messages, metrics)
                message = await self.chain.ainvoke(history)
                metrics.provider(message.response_metadata)
                return message.text

    async def stream_response(self, messages: list[ChatMessage], metrics: GenerationMetrics) -> AsyncGenerator[str, None]:
        loop = asyncio.get_running_loop()
        started_at = loop.time()
        hard_deadline = started_at + self.stream_max_seconds
        idle_deadline = started_at + self.timeout_seconds
        with self._translate_ollama_errors():
            if self.tools:
                async with asyncio.timeout_at(min(hard_deadline, idle_deadline)):
                    fragments = await self.tool_workflow.ainvoke((messages, metrics))
                for fragment in fragments:
                    metrics.first_text()
                    yield fragment
                return
            async with asyncio.timeout_at(min(hard_deadline, idle_deadline)):
                history = await self._prepare_history(messages, metrics)
            async with _close_upstream_on_exit(), aclosing(self.chain.astream(history)) as chunks:
                while True:
                    deadline = min(hard_deadline, idle_deadline)
                    if loop.time() >= deadline:
                        raise GenerationTimeoutError
                    async with asyncio.timeout_at(deadline):
                        chunk = await anext(chunks, None)
                    if chunk is None:
                        return
                    if chunk.response_metadata.get("done") is True:
                        metrics.provider(chunk.response_metadata)
                    if chunk.text:
                        metrics.first_text()
                        idle_deadline = loop.time() + self.timeout_seconds
                        yield chunk.text
