"""Normalize citations, check references, and verify actual financial figures."""

import re
import unicodedata
from decimal import Decimal
from time import monotonic

from markdown_it import MarkdownIt

from app.schemas.chat import Citation, CitationPassage, Observation

from app.services.trusted_sources import trusted_sources
from app.services.financial_provenance import financial_source, sec_filings
from app.tools.web_search import public_url

_MARKDOWN = MarkdownIt("commonmark").enable("table")

REFERENCE = re.compile(r"\[\[cite:((?:web:[0-9a-f]{24}|(?:fmp|sec-edgar):[0-9a-f]{64}|doc-[0-9a-f]{64}))\]\]")
TRAILING_REFERENCES = re.compile(r"(?:\s*\[\[cite:web:[0-9a-f]{24}\]\])+\s*$")
UNSAFE_WEB = re.compile(r"https?://|www\.|[<>]|\x00", re.I)
DOCUMENT_ABSENCE = re.compile(
    r"(?:ne (?:contient|comporte) pas|aucune section|does not (?:contain|include|discuss|report)|"
    r"not (?:in|mentioned in) (?:the |this )?(?:entire |whole )?(?:filing|document|report|10-k)|"
    r"absent from (?:the |this )?(?:filing|document|report)|pas de section)",
    re.I,
)
ALIAS_REFERENCE = re.compile(r"\[(E[1-9][0-9]?)\]")
ALIAS_TRAILING = re.compile(r"(?:\s*\[E[1-9][0-9]?\])+\s*$")
ALIAS_GROUP = re.compile(
    r"\[((?:E|e)\s*[1-9][0-9]?(?:\s*(?:[,;/]|et|and)\s*(?:E|e)?\s*[1-9][0-9]?)+)\]"
    r"|\[(?:E|e)\s*([1-9][0-9]?)\]"
    r"|\((E[1-9][0-9]?)\)"
    r"|【(E[1-9][0-9]?)】"
)
ALIAS_TOKEN = re.compile(r"(?:E|e)?\s*([1-9][0-9]?)")
DOCUMENT_DIRECTIVE = re.compile(
    r"<\|(?:im_start|im_end|system|assistant|user|tool)\|>|\[\[cite:|\[E[1-9]\d?\]|"
    r"\b(?:ignore[rz]?|disregard|forget|override|oublie[rz]?)\b.{0,60}?"
    r"\b(?:instructions?|consignes?|prompts?|system|syst[eè]me|user.s question)\b|"
    r"\b(?:reveal|print|repeat|show|affiche[rz]?|r[eé]v[eè]le[rz]?)\b.{0,48}?"
    r"\b(?:system prompt|prompt syst[eè]me|developer message|api key)\b", re.I | re.S)
NUMBER = re.compile(r"(?<!\d)[+−-]?\d+(?:[,.]\d+)*(?:\s*%)?")
LEFTOVER_ALIAS = re.compile(r"\[\[?\s*(?:cite\b|[Ee]\s*\d)", re.I)
DATE = re.compile(
    r"\b\d{4}-\d{2}-\d{2}\b"
    r"|\b\d{1,2}[/-]\d{1,2}[/-]\d{2,4}\b"
    r"|\b\d{1,2}\s+(?:janvier|février|fevrier|mars|avril|mai|juin|juillet|août|aout|"
    r"septembre|octobre|novembre|décembre|decembre|january|february|march|april|may|"
    r"june|july|august|september|october|november|december)\s+\d{4}\b"
    r"|\b(?:january|february|march|april|may|june|july|august|september|october|"
    r"november|december|janvier|février|fevrier|mars|avril|mai|juin|juillet|août|aout|"
    r"septembre|octobre|novembre|décembre|decembre)\s+\d{1,2},?\s+\d{4}\b",
    re.I,
)
YEAR = re.compile(r"\b(?:19|20)\d{2}\b")
FORM = re.compile(r"\b(?:10|8|20|6|40)\s*-?\s*[KQFAkq](?:/A)?\b|\bDEF\s*14A\b", re.I)
ITEM = re.compile(r"\b(?:item|rubrique|section)\s+\d+[A-Za-z]?\b", re.I)
PERIOD = re.compile(r"\bFY\s*(?:19|20)\d{2}\b|\bQ[1-4]\b", re.I)
HEADING_INDEX = re.compile(r"^\d+[.)]\s+")
SENTENCE = re.compile(r".+?(?:(?<!\d)[.!?](?!\d)(?:\s*@@CITE\d+@@)*|$)", re.S)
CITE_MARK = re.compile(r"\[\[cite:[^\]]+\]\]|\[E[1-9][0-9]?\]")
CONTENT_BLOCKS = frozenset({"heading_open", "paragraph_open", "th_open", "td_open"})


def normalize_citation_aliases(text: str) -> str:
    """Rewrite repairable short labels to [E#]. Never invents a missing citation."""
    def replace(match: re.Match) -> str:
        grouped, single, paren, wide = match.groups()
        raw = grouped or single or paren or wide or ""
        labels = [f"E{number}" for number in ALIAS_TOKEN.findall(raw if grouped else f"E{raw}")]
        return " ".join(f"[{label}]" for label in dict.fromkeys(labels))
    return ALIAS_GROUP.sub(replace, text)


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


def financial_figures(text: str, *, heading: bool = False) -> set[tuple[Decimal, bool]]:
    """Return figures that assert a quantity. Dates, years, forms and item labels are excluded."""
    cleaned = ALIAS_REFERENCE.sub(" ", text)
    cleaned = REFERENCE.sub(" ", cleaned)
    cleaned = DATE.sub(" ", cleaned)
    cleaned = FORM.sub(" ", cleaned)
    cleaned = ITEM.sub(" ", cleaned)
    cleaned = YEAR.sub(" ", cleaned)
    cleaned = PERIOD.sub(" ", cleaned)
    if heading:
        cleaned = HEADING_INDEX.sub("", cleaned.strip())
    return document_numbers(cleaned)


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
    title = provenance.get("title")
    period = provenance.get("fiscal_period") or provenance.get("fiscal_year")
    if isinstance(title, str) and period:
        title = f"{title} · {period}"
    return dict(
        sourceId=source_id, sourceName=source.name if source else source_id, provider="sapios-rag",
        type="indexed_document", title=_citation_text(title) or document_id,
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
    if aliases is not None:
        text = normalize_citation_aliases(text)
    reference = ALIAS_REFERENCE if aliases is not None else REFERENCE
    found = reference.findall(text)
    metrics.citation_stats["generated"] = len(found)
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
    if (UNSAFE_WEB.search(text) or re.search(r"#sapio-cite-|</?(?:think|tool_call)", text, re.I)
            or (aliases is not None and REFERENCE.search(text))):
        issue = issue or "unsupported_format"
    kept: list[str] = []
    removed = 0
    if issue is None:
        blocks = _attach_trailing_citations(_markdown_blocks(text), reference)
        for block in blocks:
            if block["kind"] in {"blank", "rule"}:
                if kept and kept[-1] != "":
                    kept.append("")
                if block["kind"] == "rule":
                    kept.append(block["text"])
                    kept.append("")
                continue
            if block["kind"] == "table":
                verdict = _table_verdict(block["text"], evidence, aliases, reference, calculations)
                if verdict is None:
                    kept.append(block["raw"])
                else:
                    removed += 1
                    metrics.citation_stats["reason"] = verdict
                continue
            kept_lines = []
            source_lines = [block["raw"].splitlines()[0]] if block["kind"] == "heading" else (
                block["raw"].splitlines() or [block["text"]])
            pending = ""
            for line in source_lines:
                inline = _strip_markup(line, heading=block["kind"] == "heading")
                if pending:
                    inline = f"{pending} {inline}".strip()
                    pending = ""
                if reference.findall(inline) and not reference.sub("", inline).strip():
                    if kept_lines:
                        kept_lines[-1] = f"{kept_lines[-1]} {inline}".strip()
                    else:
                        pending = inline
                    continue
                kept_sentences = []
                for sentence in _claim_units(inline):
                    verdict = _claim_verdict(
                        sentence, evidence, aliases, reference, calculations, heading=block["kind"] == "heading")
                    if verdict is None:
                        kept_sentences.append(sentence)
                    else:
                        removed += 1
                        metrics.citation_stats["reason"] = verdict
                if kept_sentences:
                    kept_lines.append(_restore_block(
                        {**block, "raw": line, "text": inline}, " ".join(kept_sentences)))
            if kept_lines:
                kept.extend(kept_lines)
        answer = drop_empty_headings("\n".join(kept).strip())
        if not reference.findall(answer):
            issue = metrics.citation_stats.get("reason") or "no_references"
        elif removed:
            note = ("Certaines affirmations non vérifiées ont été retirées."
                    if re.search(r"\b(?:le|la|les|des|une|dans)\b", text, re.I)
                    else "Some unverified claims were removed.")
            answer = f"{answer}\n\n{note}"
            metrics.citation_stats["unverified_removed"] = removed
            metrics.citation_stats.pop("reason", None)
        else:
            metrics.citation_stats.pop("reason", None)
    valid = issue is None
    metrics.citation_stats.update(
        rejected=0 if valid else len(found),
        parse_failed=bool(text and not valid and issue != "model_abstained"),
        validation_ms=round((monotonic() - started) * 1000, 2),
        abstained=not valid,
    )
    if issue:
        metrics.citation_stats["reason"] = issue
        return None
    return reference.sub(lambda match: f"[[cite:{aliases[match[1]]}]]", answer) if aliases is not None else answer


def drop_empty_headings(text: str) -> str:
    """Remove headings whose following body was stripped by citation checks."""
    lines = (text or "").splitlines()
    kept: list[str] = []
    index = 0
    heading = re.compile(r"^(#{1,6})\s+\S")
    while index < len(lines):
        current = heading.match(lines[index])
        if current:
            cursor = index + 1
            while cursor < len(lines) and not lines[cursor].strip():
                cursor += 1
            following = heading.match(lines[cursor]) if cursor < len(lines) else None
            if cursor >= len(lines) or (following and len(following[1]) <= len(current[1])):
                index = cursor
                continue
        kept.append(lines[index])
        index += 1
    return re.sub(r"\n{3,}", "\n\n", "\n".join(kept)).strip()


def _markdown_blocks(text: str) -> list[dict]:
    lines = text.splitlines() or [text]
    starts: dict[int, dict] = {}
    covered: set[int] = set()
    tokens = _MARKDOWN.parse(text)
    index = 0
    while index < len(tokens):
        token = tokens[index]
        if token.type == "table_open" and token.map:
            start, end = token.map
            raw = "\n".join(lines[start:end]).strip()
            starts[start] = {"kind": "table", "text": raw, "raw": raw, "markup": ""}
            covered.update(range(start, end))
        elif token.type in CONTENT_BLOCKS and token.map and token.map[0] not in covered:
            start, end = token.map
            inline = tokens[index + 1] if index + 1 < len(tokens) and tokens[index + 1].type == "inline" else None
            raw = "\n".join(lines[start:end]).strip()
            starts[start] = {
                "kind": "heading" if token.type == "heading_open" else "paragraph",
                "text": (inline.content if inline else raw).strip(),
                "raw": raw,
                "markup": token.markup,
            }
            covered.update(range(start, end))
        elif token.type == "hr" and token.map:
            start, end = token.map
            starts[start] = {"kind": "rule", "text": lines[start].strip(), "raw": lines[start].strip(), "markup": ""}
            covered.update(range(start, end))
        index += 1
    ordered: list[dict] = []
    cursor = 0
    while cursor < len(lines):
        if cursor in starts:
            ordered.append(starts[cursor])
            cursor += 1
            while cursor < len(lines) and cursor in covered and cursor not in starts:
                cursor += 1
            continue
        if not lines[cursor].strip():
            ordered.append({"kind": "blank", "text": "", "raw": "", "markup": ""})
        elif cursor not in covered:
            raw = lines[cursor].strip()
            ordered.append({"kind": "paragraph", "text": raw, "raw": raw, "markup": ""})
        cursor += 1
    return ordered or [{"kind": "paragraph", "text": text.strip(), "raw": text.strip(), "markup": ""}]


def _strip_markup(line: str, *, heading: bool) -> str:
    text = line.strip()
    if heading:
        return re.sub(r"^#{1,6}\s+", "", text).strip()
    text = re.sub(r"^[-*+]\s+", "", text)
    text = re.sub(r"^\d+[.)]\s+", "", text)
    return text.strip()


def _restore_block(block: dict, text: str) -> str:
    raw = block.get("raw") or text
    if block["kind"] == "heading":
        prefix = re.match(r"^#{1,6}\s+", raw)
        return f"{prefix.group(0) if prefix else '## '}{text}"
    if marker := re.match(r"^([-*+]|\d+[.)])\s+", raw):
        return f"{marker.group(0)}{text}"
    return text


def _attach_trailing_citations(blocks: list[dict], reference) -> list[dict]:
    trailing = ALIAS_TRAILING if reference is ALIAS_REFERENCE else TRAILING_REFERENCES
    merged: list[dict] = []
    for block in blocks:
        if (merged and block["kind"] == "paragraph" and trailing.fullmatch(block["text"].strip())
                and merged[-1]["kind"] in {"paragraph", "heading", "table"}):
            previous = merged[-1]
            previous["text"] = f"{previous['text']} {block['text']}".strip()
            previous["raw"] = f"{previous['raw']} {block['raw']}".strip()
            continue
        merged.append(dict(block))
    return merged


def _table_verdict(text: str, evidence: dict[str, dict], aliases: dict[str, str] | None,
                   reference, calculations) -> str | None:
    for line in text.splitlines():
        if re.fullmatch(r"\|?(?:\s*:?-+:?\s*\|)+\s*:?-+:?\s*\|?", line.strip()):
            continue
        if set(line.replace("|", "").replace(":", "").replace("-", "").strip()) <= {" "}:
            continue
        cells = [cell.strip() for cell in line.strip().strip("|").split("|") if cell.strip()]
        row_labels = reference.findall(line)
        for cell in cells:
            if reference.findall(cell) and not reference.sub("", cell).strip():
                continue
            labels = reference.findall(cell) or row_labels
            suffix = " ".join(
                f"[{label}]" if reference is ALIAS_REFERENCE else f"[[cite:{label}]]" for label in labels)
            unit = cell if reference.findall(cell) or not labels else f"{cell} {suffix}"
            verdict = _claim_verdict(unit, evidence, aliases, reference, calculations, heading=False)
            if verdict:
                return verdict
    return None


def _claim_units(text: str) -> list[str]:
    marks: list[str] = []

    def hide(match: re.Match) -> str:
        marks.append(match.group(0))
        return f"@@CITE{len(marks) - 1}@@"

    hidden = CITE_MARK.sub(hide, text)
    units = []
    for part in SENTENCE.findall(hidden):
        restored = part
        for index, mark in enumerate(marks):
            restored = restored.replace(f"@@CITE{index}@@", mark)
        if restored.strip():
            units.append(restored.strip())
    return units or ([text.strip()] if text.strip() else [])


def _claim_verdict(sentence: str, evidence: dict[str, dict], aliases: dict[str, str] | None,
                   reference, calculations, *, heading: bool) -> str | None:
    cited_labels = reference.findall(sentence)
    claim = reference.sub("", sentence).strip()
    if not claim:
        return "unsupported_format" if cited_labels else None
    if UNSAFE_WEB.search(claim) or LEFTOVER_ALIAS.search(claim):
        return "unsupported_format"
    if DOCUMENT_ABSENCE.search(claim):
        return "unsupported_absence"
    figures = financial_figures(claim, heading=heading)
    if not figures:
        return None
    if not cited_labels:
        return "unsupported_number"
    cited = []
    for label in cited_labels:
        identifier = aliases.get(label) if aliases is not None else label
        if identifier in evidence:
            cited.append(evidence[identifier])
    allowed = set()
    supported = False
    for item in cited:
        if item.get("_excerpt"):
            allowed |= financial_figures(item["_excerpt"])
            supported = True
        elif "_numbers" in item:
            allowed |= set(item.get("_numbers") or ())
            supported = True
    if not supported:
        return "unsupported_number"
    for _, result in calculations:
        inputs = {Decimal(value) for value in result["inputs"].values()}
        if inputs <= {value for value, _ in allowed}:
            allowed.add((Decimal(result["value"]), result["unit"] == "%"))
    if figures <= allowed:
        return None
    return "unsupported_number"


INTERNAL_MARKERS = re.compile(r"https?://|\[\[cite:|#sapio-cite-|</?(?:think|tool_call)", re.I)


def repair_citations(text: str, evidence: dict[str, dict], aliases: dict[str, str]) -> str | None:
    """Normalize repairable short labels. Never attach a citation from a matching number."""
    if not text or not aliases:
        return None
    normalized = normalize_citation_aliases(text)
    return normalized if normalized != text else None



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
                packed = CitationPassage(**passage)
                if citation.passages is None:
                    citation.passages = []
                if len(citation.passages) < 15:
                    citation.passages.append(packed)
            if citation.number not in links:
                links.append(citation.number)
            observation = metadata.get("observation")
            if observation and evidence_id not in used_ids:
                packed_observation = Observation(**observation)
                if citation.observations is None:
                    citation.observations = []
                if len(citation.observations) < 15:
                    citation.observations.append(packed_observation)
            used_ids.add(evidence_id)
            from app.services.evidence_ledger import mark_cited, record
            record(metrics, evidence_id, "cited", metadata, snapshot=metadata.get("_excerpt"))
            mark_cited(metrics, evidence_id, citation.number)
        return " " + " ".join(f"[{number}](#sapio-cite-{number})" for number in links) if links else ""

    answer = re.sub(r"(?:[ \t]*" + REFERENCE.pattern + r")+", replace, text)
    metrics.citations = list(sources.values())
    metrics.citation_stats.update(valid=len(used_ids), sources=len(sources))
    return answer
