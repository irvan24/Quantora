"""Validate model references against evidence provided in this generation."""

import re
from time import monotonic

from app.schemas.chat import Citation, Observation

from app.services.trusted_sources import trusted_sources
from app.tools.web_search import public_url

REFERENCE = re.compile(r"\[\[cite:((?:web:[0-9a-f]{24}|fmp:[0-9a-f]{64}))\]\]")
TRAILING_REFERENCES = re.compile(r"(?:\s*\[\[cite:web:[0-9a-f]{24}\]\])+\s*$")
UNSAFE_WEB = re.compile(r"https?://|www\.|[<>]|\[|\]|\x00", re.I)
ALIAS_REFERENCE = re.compile(r"\[(E[1-9][0-9]?)\]")
ALIAS_TRAILING = re.compile(r"(?:\s*\[E[1-9][0-9]?\])+\s*$")
STRUCTURAL_HEADINGS = frozenset({
    "summary", "overview", "key points", "risk factors", "item 1a. risk factors", "sources",
    "sources and references", "financial statements", "limitations",
    "résumé", "vue d’ensemble", "points clés", "facteurs de risque", "sources et références", "limites",
})
MARKDOWN_HEADING = re.compile(r"^(?:#{1,6}\s+(.+?)(?:\s+#+)?|\*\*(.+?)\*\*)$")


def _structural_heading(line: str) -> bool:
    match = MARKDOWN_HEADING.fullmatch(line)
    if match is None:
        return False
    label = (match[1] or match[2]).strip().removeprefix("**").removesuffix("**").strip()
    return label.rstrip(":").casefold() in STRUCTURAL_HEADINGS


CITATION_PROMPT = """
For web facts, write one plain-text claim per line. End each line with the supplied
cite label in brackets, for example [E1] or [E1] [E2]. No headings or URLs.
Use only excerpts supporting the claim. If insufficient, answer INSUFFICIENT_EVIDENCE.
Use the separate evidence_id only for web_extract. For a specific filing section,
extract it when the search excerpt does not cover it.
"""



def web_metadata(item: dict) -> dict | None:
    url = item.get("canonical_url")
    destination = public_url(url) if isinstance(url, str) else None
    if destination is None or destination != (url, item.get("source_id")) or item.get("provider") != "parallel":
        return None
    source = trusted_sources().get_source(item["source_id"])
    if source is None:
        return None
    return dict(sourceId=source.id, sourceName=source.name, provider="parallel", title=item["title"],
                type=item.get("document_type") or "web_publication", url=url, publicationDate=item.get("publication_date"),
                retrievedAt=item.get("retrieved_at"), documentIdentifier=item.get("document_identifier"),
                originalPublisher=item.get("original_publisher"))


def financial_metadata(records: list[dict], calculations: list[tuple]) -> dict[str, dict]:
    source = trusted_sources().get_source("fmp")
    if source is None or source.availability != "conditional":
        return {}
    methods = {
        row.get("evidenceId"): "Percentage change = (new value − initial value) / initial value × 100"
        for name, result in calculations if name == "calculate_percentage_change"
        for row in result.get("evidence", [])
    }
    evidence = {}
    for record in records:
        data = record.get("data")
        if record.get("sourceId") != "fmp" or record.get("provider") != "FMP" or record.get("status") != "available" or not isinstance(data, dict):
            continue
        for fact in data.get("facts", ()):
            evidence_id = fact.get("evidenceId", "")
            if not re.fullmatch(r"fmp:[0-9a-f]{64}", evidence_id) or fact.get("status") != "available":
                continue
            period = " ".join(filter(None, (fact.get("fiscalPeriod"), fact.get("fiscalYear"))))
            evidence[evidence_id] = dict(
                sourceId=source.id, sourceName=source.name, provider="FMP", type="financial_data",
                title="Financial statement observations", retrievedAt=record.get("retrievedAt"),
                originalPublisher=record.get("originalPublisher"),
                observation=dict(symbol=data.get("symbol"), metric=fact.get("metric"), reportingPeriod=period or None,
                                 observationDate=fact.get("periodEnd"), currency=fact.get("currency"),
                                 unit=fact.get("unit"), methodology=methods.get(evidence_id)),
            )
    return evidence


def validate_web_text(text: str, evidence: dict[str, dict], metrics,
                      aliases: dict[str, str] | None = None) -> str | None:
    started = monotonic()
    reference = ALIAS_REFERENCE if aliases is not None else REFERENCE
    trailing = ALIAS_TRAILING if aliases is not None else TRAILING_REFERENCES
    found = reference.findall(text)
    metrics.citation_stats["generated"] = len(found)
    lines: list[str] = []
    previous_line = False
    for line in text.splitlines():
        line = line.strip()
        if not line:
            previous_line = False
            continue
        if previous_line and re.fullmatch(r"=+|-+", line) and not lines[-1].startswith("#"):
            lines[-1] = ("# " if line.startswith("=") else "## ") + lines[-1]
        elif lines and trailing.fullmatch(line):
            lines[-1] += " " + line
        else:
            lines.append(line)
        previous_line = True
    issue = None
    if not found:
        if text.strip() == "INSUFFICIENT_EVIDENCE":
            issue = "model_abstained"
        elif re.search(r"\[\[?\s*(?:cite\b|E\d)", text, re.I):
            issue = "malformed_reference"
        else:
            issue = "no_references"
    resolved = [aliases.get(item) for item in found] if aliases is not None else found
    if any(item not in evidence for item in resolved):
        issue = "unknown_reference"
    for index, line in enumerate(lines):
        if _structural_heading(line):
            continue
        match = trailing.search(line)
        if match is None and line[-1:] in ".!?":
            terminal = line[-1]
            match = trailing.search(line[:-1])
            if match:
                line = line[:match.start()].rstrip() + terminal + " " + match[0].strip()
                lines[index] = line
                match = trailing.search(line)
        if match is None or not line[:match.start()].strip() or UNSAFE_WEB.search(line[:match.start()]):
            issue = issue or "unsupported_format"
            break
    valid = issue is None
    metrics.citation_stats.update(rejected=0 if valid else len(found), parse_failed=bool(text and not valid and issue != "model_abstained"),
                                  validation_ms=round((monotonic() - started) * 1000, 2), abstained=not valid)
    if issue:
        metrics.citation_stats["reason"] = issue
    if not valid:
        return None
    answer = "\n".join(lines)
    return reference.sub(lambda match: f"[[cite:{aliases[match[1]]}]]", answer) if aliases is not None else answer



def publish_citations(text: str, evidence: dict[str, dict], metrics) -> str:
    sources: dict[str, Citation] = {}
    used_ids: set[str] = set()

    def replace(match):
        links = []
        for evidence_id in REFERENCE.findall(match[0]):
            metadata = evidence.get(evidence_id)
            if metadata is None:
                continue
            key = metadata.get("url") or metadata["sourceId"]
            if key not in sources:
                sources[key] = Citation(number=len(sources) + 1, **metadata)
            citation = sources[key]
            if citation.number not in links:
                links.append(citation.number)
            observation = metadata.get("observation")
            if observation and evidence_id not in used_ids:
                if citation.observations is None:
                    citation.observations = []
                citation.observations.append(Observation(**observation))
            used_ids.add(evidence_id)
        return " " + " ".join(f"[{number}](#sapio-cite-{number})" for number in links) if links else ""

    answer = re.sub(r"(?:[ \t]*" + REFERENCE.pattern + r")+", replace, text)
    metrics.citations = list(sources.values())
    metrics.citation_stats.update(valid=len(used_ids), sources=len(sources))
    return answer
