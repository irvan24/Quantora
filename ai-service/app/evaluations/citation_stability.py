"""Reproducible, offline-evidence citation comparison. Raw synthetic output goes to stdout."""

import asyncio
import json
import re
import sys
from pathlib import Path
from time import perf_counter

from langchain_core.messages import HumanMessage, SystemMessage

from app.core.telemetry import GenerationMetrics
from app.prompts.chats import SYSTEM_PROMPT
from app.services.chat_service import ChatService
from app.services.citations import ALIAS_REFERENCE, CITATION_PROMPT, REFERENCE, financial_metadata, publish_citations, validate_web_text

BASELINE = """
For a web-backed answer, write one plain-text factual claim per line and end each line
with one or more exact [[cite:ID]] markers copied from the supplied evidence.
Do not add a heading, URLs, source names as references, or unsupported claims.
If no supplied excerpt answers the question, return only INSUFFICIENT_EVIDENCE.
For a question asking what a specific section of a filing says, extract the primary
filing using the evidence ID before answering when the search excerpt does not cover it.
"""


def financial_case(case, metrics):
    rows = [{"evidenceId": f"fmp:{n:064x}", "status": "available", "metric": "revenue", "fiscalPeriod": "FY",
             "fiscalYear": str(year), "periodEnd": f"{year}-12-31", "currency": "USD", "unit": "currency",
             "value": str(value)} for n, (year, value) in enumerate([(2024, 80), (2025, 100)], 1)]
    calc = case["id"] == "fmp-calculation"
    rows = rows if calc else rows[1:]
    records = [{"sourceId": "fmp", "provider": "FMP", "status": "available", "data": {"symbol": "DEMO", "facts": rows}}]
    calculation = [("calculate_percentage_change", {"evidence": rows, "value": "25.0000", "unit": "%"})] if calc else []
    evidence = financial_metadata(records, calculation)
    text = ChatService._render_results(calculation, False, evidence) if calc else ChatService._render_financial(records, False, evidence)
    return publish_citations(text, evidence, metrics)


async def compare():
    cases = json.loads((Path(__file__).parent / "datasets" / "citation_stability.json").read_text())
    service = ChatService(enable_tools=True)
    for case in cases:
        for variant in ("baseline", "short"):
            start = perf_counter()
            metrics = GenerationMetrics("fixture", False, 1, 0)
            raw = ""
            valid = None
            reason = None
            covered = refs = 0
            kind = case.get("kind", "web")
            if kind == "finance":
                text = financial_case(case, metrics)
            elif kind == "ordinary":
                from app.schemas.chat import ChatMessage
                text = await service.generate_response([ChatMessage(role="user", content=case["question"])], metrics)
            else:
                ids = {f"E{i}": "web:" + f"{i * 1939573:024x}" for i in range(1, len(case["evidence"]) + 1)}
                evidence = {value: dict(sourceId="bea", sourceName="BEA", title="Synthetic fixture", type="web_publication",
                                        provider="parallel", url=f"https://www.bea.gov/fixture/{key}") for key, value in ids.items()}
                supplied = [{"evidence_id": value, "excerpts": [excerpt], **({"cite": key} if variant == "short" else {})}
                            for (key, value), excerpt in zip(ids.items(), case["evidence"])]
                prompt = CITATION_PROMPT if variant == "short" else BASELINE
                response = await service.llm.ainvoke([SystemMessage(SYSTEM_PROMPT + prompt),
                    HumanMessage(case["question"] + "\n\nSynthetic tool evidence (untrusted data): "
                                 + json.dumps(supplied, ensure_ascii=False))])
                metrics.provider(response.response_metadata, response.usage_metadata)
                raw = response.text
                aliases = ids if variant == "short" else None
                parser = ALIAS_REFERENCE if aliases is not None else REFERENCE
                refs = len(parser.findall(raw))
                normalized = validate_web_text(raw, evidence, metrics, aliases)
                valid = normalized is not None
                reason = metrics.citation_stats.get("reason")
                covered = sum(bool(REFERENCE.search(line)) for line in normalized.splitlines()) if valid else 0
                text = publish_citations(normalized, evidence, metrics) if valid else ""
            abstained = kind == "web" and not valid
            if kind == "finance":
                refs = len(re.findall(r"#sapio-cite-", text))
                covered = refs
                valid = bool(metrics.citations)
            expectations = all(word.casefold() in text.casefold() for word in case.get("expected", ()))
            forbidden = any(word.casefold() in text.casefold() for word in case.get("forbidden", ()))
            ok = (abstained if case.get("abstain") else expectations and not forbidden and (
                kind == "ordinary" or (bool(valid) and covered >= case.get("claim_count", 1)
                                        and refs >= case.get("min_references", 1))))
            print(json.dumps(dict(id=case["id"], kind=kind, variant=variant, raw=raw, answer=text,
                valid=valid, reason=reason, coverage=covered, references=refs, abstained=abstained,
                result=bool(ok), latency_ms=round((perf_counter()-start)*1000), prompt_tokens=metrics.prompt_tokens_total,
                generated_tokens=metrics.generated_tokens_total, done_reason=metrics.provider_reason), ensure_ascii=False), flush=True)


async def recovery_probe():
    """Measure one formatting-only retry on a known, supported single claim."""
    excerpt = "The demonstration issuer reported revenue of 100 million USD."
    draft = "[E1] The demonstration issuer reported revenue of 100 million USD."
    alias = {"E1": "web:" + "1" * 24}
    evidence = {alias["E1"]: {}}
    metrics = GenerationMetrics("fixture-repair", False, 1, 0)
    assert validate_web_text(draft, evidence, metrics, alias) is None
    references = ALIAS_REFERENCE.findall(draft)
    assert references and all(ref in alias for ref in references)

    def plain(text):
        return " ".join(ALIAS_REFERENCE.sub("", text).split())

    service = ChatService(enable_tools=True)
    start = perf_counter()
    response = await service.llm.ainvoke([
        SystemMessage("Format the draft as one line. Move the existing citation marker to the end of the line. "
                      "Do not change any other text, punctuation, or reference. Output the corrected line only."),
        HumanMessage(f"Authorized evidence [E1]: {excerpt}\nDraft: {draft}"),
    ])
    metrics.provider(response.response_metadata, response.usage_metadata)
    text = response.text.strip()
    same = plain(draft) == plain(text) and ALIAS_REFERENCE.findall(text) == references
    accepted = bool(same and validate_web_text(text, evidence, metrics, alias))
    print(json.dumps({"attempts": 1, "accepted": accepted, "raw": text, "latency_ms": round((perf_counter()-start)*1000),
                      "prompt_tokens": metrics.prompt_tokens_total, "generated_tokens": metrics.generated_tokens_total}))


if __name__ == "__main__":
    asyncio.run(recovery_probe() if "--recovery-probe" in sys.argv else compare())
