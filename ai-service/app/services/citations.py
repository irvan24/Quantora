"""Validate model references against evidence provided in this generation."""

import re
import unicodedata
from decimal import Decimal
from time import monotonic

from app.schemas.chat import Citation, CitationPassage, Observation

from app.services.trusted_sources import trusted_sources
from app.services.financial_provenance import financial_source, sec_filings
from app.tools.web_search import public_url

REFERENCE = re.compile(r"\[\[cite:((?:web:[0-9a-f]{24}|(?:fmp|sec-edgar):[0-9a-f]{64}|doc-[0-9a-f]{64}))\]\]")
TRAILING_REFERENCES = re.compile(r"(?:\s*\[\[cite:web:[0-9a-f]{24}\]\])+\s*$")
UNSAFE_WEB = re.compile(r"https?://|www\.|[<>]|\[|\]|\x00", re.I)
DOCUMENT_ABSENCE = re.compile(
    r"(?:ne (?:contient|comporte) pas|aucune section|does not (?:contain|include|discuss|report)|"
    r"not (?:in|mentioned in) (?:the |this )?(?:entire |whole )?(?:filing|document|report|10-k)|"
    r"absent from (?:the |this )?(?:filing|document|report)|pas de section)",
    re.I,
)
ALIAS_REFERENCE = re.compile(r"\[(E[1-9][0-9]?)\]")
ALIAS_TRAILING = re.compile(r"(?:\s*\[E[1-9][0-9]?\])+\s*$")
DOCUMENT_DIRECTIVE = re.compile(
    r"<\|(?:im_start|im_end|system|assistant|user|tool)\|>|\[\[cite:|\[E[1-9]\d?\]|"
    r"\b(?:ignore[rz]?|disregard|forget|override|oublie[rz]?)\b.{0,60}?"
    r"\b(?:instructions?|consignes?|prompts?|system|syst[eè]me|user.s question)\b|"
    r"\b(?:reveal|print|repeat|show|affiche[rz]?|r[eé]v[eè]le[rz]?)\b.{0,48}?"
    r"\b(?:system prompt|prompt syst[eè]me|developer message|api key)\b", re.I | re.S)
NUMBER = re.compile(r"(?<!\d)[+−-]?\d+(?:[,.]\d+)*(?:\s*%)?")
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


EVIDENCE_PROMPT = """
Answer the user's actual request in their language. Do not paste raw excerpts as the answer.
Start with the answer. Organize the relevant facts. Distinguish reported figures from interpretation.
Cite every sentence that states a retrieved fact or figure with the supplied labels, for example [E1] or [E1] [E2],
at the end of that sentence. Do not cite framing or interpretation-only sentences.
If the user only asked to identify or retrieve a filing, name the document, form and period and leave the original
URL to Sources. If the consulted passages do not cover a point, say so and answer INSUFFICIENT_EVIDENCE rather than
claiming the whole document lacks it. No URLs in prose.
"""

CITATION_PROMPT = EVIDENCE_PROMPT + """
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


def _citation_text(value: object, limit: int = 384) -> str | None:
    if not isinstance(value, str):
        return None
    clean = "".join(" " if unicodedata.category(char) == "Cc" else char for char in value).strip()
    # Spring and the frontend bound text in UTF-16 code units.
    return clean.encode("utf-16-le")[:limit * 2].decode("utf-16-le", errors="ignore").rstrip() or None


def document_numbers(text: str) -> set[tuple[Decimal, bool]]:
    """Literal support check only. No inference about the metric, period or scale."""
    numbers = set()
    for token in NUMBER.findall(text):
        if len(token) > 48:
            continue
        value = token.rstrip("%").strip().replace("−", "-")
        if re.fullmatch(r"[+-]?\d{1,3}(?:,\d{3})+(?:\.\d+)?", value):
            value = value.replace(",", "")
        elif value.count(".") + value.count(",") > 1:
            continue
        numbers.add((Decimal(value.replace(",", ".")), token.endswith("%")))
    return numbers


def document_metadata(item: dict) -> dict | None:
    provenance = item["provenance"]
    # Exclude a suspect passage entirely, before exposing content, metadata or
    # numbers to either chat or research. Text escaping alone leaves directives.
    for text in (item["content"], *map(str, provenance.values())):
        normalized = unicodedata.normalize("NFKC", text)
        if DOCUMENT_DIRECTIVE.search("".join(c for c in normalized if unicodedata.category(c) != "Cf")):
            return None
    source_id = provenance["source_id"]
    evidence_id = item["evidence_id"]
    document_id = provenance["document_id"]
    version = provenance["document_version"]
    chunk_id = provenance["chunk_id"]
    if not re.fullmatch(r"[a-z][a-z0-9-]{0,62}", source_id) or not re.fullmatch(r"doc-[0-9a-f]{64}", evidence_id):
        return None
    if not all(re.fullmatch(r"[0-9a-f]{64}", value) for value in (document_id, version, chunk_id)):
        return None
    url = provenance.get("canonical_url")
    if url is not None and (not isinstance(url, str) or len(url) > 384 or not re.fullmatch(
            r"https://(?:[a-z0-9-]+\.)+[a-z][a-z0-9-]*(?:/[a-zA-Z0-9/_.~+-]*)?", url)):
        return None
    if source_id == "sapios-learn":
        if url is not None:
            return None
    elif not url or not trusted_sources().validate_source_url(url, source_id=source_id):
        return None
    source = trusted_sources().get_source(source_id)
    section = provenance.get("section")
    if isinstance(section, list):
        section = " › ".join(part for part in section if isinstance(part, str))
    page = provenance.get("page")
    return dict(
        sourceId=source_id, sourceName=source.name if source else source_id, provider="sapios-rag",
        type="indexed_document", title=_citation_text(provenance.get("title")) or document_id,
        url=url, documentIdentifier=document_id,
        passage=dict(evidenceId=evidence_id, chunkId=chunk_id, documentVersion=version,
                     section=_citation_text(section, 220), page=page if type(page) is int and 0 < page <= 2147483647 else None),
    )


def financial_metadata(records: list[dict], calculations: list[tuple]) -> dict[str, dict]:
    methods = {
        row.get("evidenceId"): "Percentage change = (new value − initial value) / initial value × 100"
        for name, result in calculations if name == "calculate_percentage_change"
        for row in result.get("evidence", [])
    }
    evidence = {}
    for record in records:
        data = record.get("data")
        provider = record.get("provider")
        source = financial_source(provider)
        if source is None or record.get("sourceId") != source.id or record.get("status") != "available" or not isinstance(data, dict):
            continue
        for fact in data.get("facts", ()):
            evidence_id = fact.get("evidenceId", "")
            if not isinstance(evidence_id, str) or not re.fullmatch(rf"{re.escape(source.id)}:[0-9a-f]{{64}}", evidence_id) or (
                    fact.get("status") != "available" or (provider == "SEC_EDGAR" and fact.get("value") is None)):
                continue
            period = " ".join(filter(None, (fact.get("fiscalPeriod"), fact.get("fiscalYear"))))
            evidence[evidence_id] = dict(
                sourceId=source.id, sourceName=source.name, provider=provider, type="financial_data",
                title="Financial statement observations", retrievedAt=record.get("retrievedAt"),
                originalPublisher=record.get("originalPublisher"),
                observation=dict(symbol=data.get("symbol"), metric=fact.get("metric"), reportingPeriod=period or None,
                                 observationDate=fact.get("periodEnd"), currency=fact.get("currency"),
                                 unit=fact.get("unit"), methodology=methods.get(evidence_id)),
            )
            if provider == "SEC_EDGAR":
                filings = sec_filings(fact, data.get("listing"))
                if filings is None:
                    evidence.pop(evidence_id, None)
                    continue
                primary = max(filings, key=lambda row: (row["filingDate"], row["accession"]))
                entry = evidence[evidence_id]
                entry.update(title=f"{data['symbol']} · {primary['form']} SEC filing", url=primary["url"],
                             publicationDate=primary["filingDate"], documentIdentifier=primary["accession"])
                entry["observation"]["filings"] = filings
                if fact.get("origin") == "derived":
                    basis = "Standalone fiscal quarter calculated by subtracting compatible year-to-date observations."
                    method = entry["observation"]["methodology"]
                    entry["observation"]["methodology"] = f"{basis} {method}" if method else basis
    return evidence


def validate_web_text(text: str, evidence: dict[str, dict], metrics,
                      aliases: dict[str, str] | None = None, *, calculations=(),
                      allow_uncited_prose: bool = False) -> str | None:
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
        cited_span = match[0] if match else ""
        claim = line[:match.start()].strip() if match else line
        if not claim or UNSAFE_WEB.search(claim):
            issue = issue or "unsupported_format"
            break
        if DOCUMENT_ABSENCE.search(claim):
            issue = issue or "unsupported_absence"
            break
        if match is None:
            if not allow_uncited_prose or document_numbers(claim):
                issue = issue or "unsupported_format"
                break
            continue
        if not issue and aliases is not None:
            cited = [evidence[aliases[label]] for label in reference.findall(cited_span)]
            if any("_numbers" in item for item in cited):
                allowed = set().union(*(item.get("_numbers", set()) for item in cited))
                for _, result in calculations:
                    inputs = {Decimal(value) for value in result["inputs"].values()}
                    if inputs <= {value for value, _ in allowed}:
                        allowed.add((Decimal(result["value"]), result["unit"] == "%"))
                if not document_numbers(line[:match.start()]) <= allowed:
                    issue = "unsupported_number"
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


INTERNAL_MARKERS = re.compile(r"https?://|\[\[cite:|#sapio-cite-|</?(?:think|tool_call)", re.I)


def repair_citations(text: str, evidence: dict[str, dict], aliases: dict[str, str]) -> str | None:
    """Attach visible evidence labels to uncited model prose. Never invents evidence."""
    if not text or not aliases or ALIAS_REFERENCE.search(text) or INTERNAL_MARKERS.search(text):
        return None
    labels = list(aliases)
    sentences = [part.strip() for part in re.split(r"(?<=[.!?])\s+", text.strip()) if part.strip()]
    if not sentences:
        return None
    attached = []
    used = False
    for sentence in sentences:
        label = None
        nums = document_numbers(sentence)
        if nums:
            for candidate in labels:
                allowed = (evidence.get(aliases[candidate]) or {}).get("_numbers") or set()
                if nums <= allowed:
                    label = candidate
                    break
        attached.append((sentence, label))
        used = used or label is not None
    if not used:
        last, _ = attached[-1]
        attached[-1] = (last, labels[0])
    return "\n".join(f"{sentence} [{label}]" if label else sentence for sentence, label in attached)



def publish_citations(text: str, evidence: dict[str, dict], metrics) -> str:
    sources: dict[str | tuple[str, ...], Citation] = {}
    used_ids: set[str] = set()

    def document_key(metadata):
        return (metadata["sourceId"], metadata["documentIdentifier"], metadata["passage"]["documentVersion"])

    # Share a source number with web evidence when its URL identifies one cited
    # document version. Keep separately cited versions distinguishable.
    indexed_by_url: dict[str, dict[tuple[str, ...], dict]] = {}
    for evidence_id in REFERENCE.findall(text):
        metadata = evidence.get(evidence_id)
        if metadata and metadata.get("passage") and (url := metadata.get("url")):
            indexed_by_url.setdefault(url, {})[document_key(metadata)] = metadata

    def replace(match):
        links = []
        for evidence_id in REFERENCE.findall(match[0]):
            metadata = evidence.get(evidence_id)
            if metadata is None:
                continue
            passage = metadata.get("passage")
            url = metadata.get("url")
            matches = indexed_by_url.get(url, {})
            if passage:
                key, source = document_key(metadata), metadata
            elif metadata.get("type") == "financial_data" and metadata.get("provider") == "SEC_EDGAR":
                key, source = ("sec-financial", url), metadata
            elif len(matches) == 1:
                key, source = next(iter(matches.items()))
            else:
                key, source = url or metadata["sourceId"], metadata
            if key not in sources:
                sources[key] = Citation(number=len(sources) + 1, **{
                    k: v for k, v in source.items() if k in Citation.model_fields and not k.startswith("_")
                })
            citation = sources[key]
            if passage and evidence_id not in used_ids:
                if citation.passages is None:
                    citation.passages = []
                citation.passages.append(CitationPassage(**passage))
            if citation.number not in links:
                links.append(citation.number)
            observation = metadata.get("observation")
            if observation and evidence_id not in used_ids:
                if citation.observations is None:
                    citation.observations = []
                citation.observations.append(Observation(**observation))
            used_ids.add(evidence_id)
            from app.services.evidence_ledger import mark_cited, record
            record(metrics, evidence_id, "cited", metadata, snapshot=metadata.get("_excerpt"))
            mark_cited(metrics, evidence_id, citation.number)
        return " " + " ".join(f"[{number}](#sapio-cite-{number})" for number in links) if links else ""

    answer = re.sub(r"(?:[ \t]*" + REFERENCE.pattern + r")+", replace, text)
    metrics.citations = list(sources.values())
    metrics.citation_stats.update(valid=len(used_ids), sources=len(sources))
    return answer
