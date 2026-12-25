"""Local citation diagnostics. Never enabled in production. Never logs private text."""

from __future__ import annotations

import json
import os
import re
import stat
from pathlib import Path
from uuid import UUID

from app.core.config import settings
from app.services.citations import (
    ALIAS_REFERENCE, UNSAFE_WEB, _claim_units, _claim_verdict, _markdown_blocks,
    financial_figures, normalize_citation_aliases,
)

BLOCKING = frozenset({"unknown_reference", "unsafe_output", "internal_marker", "private_context"})
CLAIM = frozenset({"unsupported_number", "unsupported_absence", "model_abstained"})
FORMAT = frozenset({"unsupported_format", "malformed_reference", "no_references"})
DIAGNOSTIC_DIR = Path(os.environ.get(
    "SAPIO_CITATION_DIAGNOSTIC_DIR",
    str(Path.home() / ".sapio" / "citation-diagnostic"),
))
INTERNAL = re.compile(r"\[\[cite:|#sapio-cite-|</?(?:think|thinking|tool_call)", re.I)
REASONING = re.compile(r"<(think|thinking|tool_call)\b[^>]*>.*?</\1>", re.I | re.S)
PUBLISHED_MARKER = re.compile(r"\[([1-9][0-9]?)\]\(#sapio-cite-([1-9][0-9]?)\)")


def diagnostic_enabled() -> bool:
    return bool(settings.sapio_citation_diagnostic) and settings.sapio_runtime == "local"


def inspect_citations(text: str, evidence: dict[str, dict], aliases: dict[str, str], *,
                      calculations=(), allow_uncited_prose: bool = False) -> dict:
    raw = text or ""
    normalized = normalize_citation_aliases(raw)
    findings: list[dict] = []
    recognized = []
    for label in ALIAS_REFERENCE.findall(normalized):
        identifier = aliases.get(label)
        recognized.append({"label": label, "known": identifier in evidence})
        if identifier not in evidence:
            findings.append(_finding("unknown_reference", label, normalized, normalized.find(f"[{label}]")))
    if not ALIAS_REFERENCE.findall(normalized):
        if normalized.strip() == "INSUFFICIENT_EVIDENCE":
            findings.append(_finding("model_abstained", "INSUFFICIENT_EVIDENCE", normalized, 0))
        elif match := re.search(r"\[\[?\s*(?:cite\b|E\d)", normalized, re.I):
            findings.append(_finding("malformed_reference", match[0], normalized, match.start()))
        elif normalized.strip():
            findings.append(_finding("no_references", "", normalized, 0))
    if match := (UNSAFE_WEB.search(normalized) or INTERNAL.search(normalized)):
        rule = "internal_marker" if INTERNAL.search(normalized) else "unsafe_output"
        findings.append(_finding(rule, match[0], normalized, match.start()))
    for block in _markdown_blocks(normalized):
        if block["kind"] in {"blank", "rule", "table"}:
            continue
        heading = block["kind"] == "heading"
        for sentence in _claim_units(block["text"] if heading else block["raw"]):
            verdict = _claim_verdict(
                sentence, evidence, aliases, ALIAS_REFERENCE, calculations, heading=heading)
            if verdict is None:
                continue
            claim = ALIAS_REFERENCE.sub("", sentence).strip()
            figures = financial_figures(claim, heading=heading)
            token = next((f"{value}{'%' if percent else ''}" for value, percent in figures), claim[:24])
            findings.append(_finding(verdict, str(token), sentence, max(sentence.find(str(token)), 0)))
    blocking = [item for item in findings if item["rule"] in BLOCKING]
    shadow = [item for item in findings if item["rule"] in FORMAT and item.get("detail") != "uncited_claim"]
    claims = [item for item in findings if item["rule"] in CLAIM or item.get("detail") == "uncited_claim"]
    return {
        "raw": raw,
        "normalized": normalized,
        "recognized": recognized,
        "findings": findings,
        "blocking": blocking,
        "shadow": shadow,
        "claims": claims,
        "can_shadow_publish": bool(normalized.strip()) and not blocking and not claims,
    }


def resolve_shadow_text(text: str, aliases: dict[str, str], evidence: dict[str, dict]) -> str:
    normalized = normalize_citation_aliases(text)

    def replace(match: re.Match) -> str:
        identifier = aliases.get(match[1])
        return f"[[cite:{identifier}]]" if identifier in evidence else ""

    return ALIAS_REFERENCE.sub(replace, normalized)


def render_diagnostic_report(draft_report: dict | None, synthesis_report: dict | None,
                             published: str, french: bool) -> str:
    report = synthesis_report or draft_report or {}
    findings = list(report.get("findings") or [])
    if draft_report and synthesis_report:
        findings = list(draft_report.get("findings") or []) + list(synthesis_report.get("findings") or [])
    recognized = [item["label"] for item in report.get("recognized") or [] if item.get("known")]
    lines = [
        "",
        "---",
        "Diagnostic local des citations" if french else "Local citation diagnostic",
        ("Citations reconnues : " if french else "Recognized citations: ") + (", ".join(recognized) or "—"),
    ]
    if findings:
        lines.append("Affirmations ou règles en échec :" if french else "Failed claims or rules:")
        seen = set()
        for item in findings:
            key = (item.get("rule"), item.get("token"), item.get("excerpt"))
            if key in seen:
                continue
            seen.add(key)
            excerpt = _chat_safe((item.get("excerpt") or "").replace("\n", " ")[:180])
            token = _chat_safe(item.get("token") or "—")
            character = _chat_safe(item.get("character") or "—")
            lines.append(f"- {item['rule']}: `{token}` / `{character}` — {excerpt}")
            if len(seen) >= 12:
                break
    else:
        lines.append("Aucun rejet." if french else "No rejection.")
    if draft_report:
        lines.extend([
            "",
            "Brouillon brut DeepSeek :" if french else "Raw DeepSeek draft:",
            _chat_safe(draft_report.get("raw")),
            "",
            "Brouillon après normalisation :" if french else "Draft after normalization:",
            _chat_safe(draft_report.get("normalized")),
        ])
    if synthesis_report:
        lines.extend([
            "",
            "Synthèse brute DeepSeek :" if french else "Raw DeepSeek synthesis:",
            _chat_safe(synthesis_report.get("raw")),
            "",
            "Synthèse après normalisation :" if french else "Synthesis after normalization:",
            _chat_safe(synthesis_report.get("normalized")),
        ])
    lines.extend([
        "",
        "Réponse publiée :" if french else "Published response:",
        _chat_safe(published),
    ])
    return "\n".join(lines)


def write_diagnostic(request_id: str, payload: dict, *, public_query: bool = False,
                     private_evidence: bool = True) -> Path | None:
    if not diagnostic_enabled() or not public_query or private_evidence:
        return None
    try:
        request_id = str(UUID(request_id))
    except (TypeError, ValueError):
        return None
    if DIAGNOSTIC_DIR.exists() and DIAGNOSTIC_DIR.is_symlink():
        return None
    DIAGNOSTIC_DIR.mkdir(mode=0o700, parents=True, exist_ok=True)
    if DIAGNOSTIC_DIR.is_symlink():
        return None
    directory = DIAGNOSTIC_DIR.resolve()
    info = directory.lstat()
    if not stat.S_ISDIR(info.st_mode) or info.st_uid != os.getuid() or stat.S_ISLNK(info.st_mode):
        return None
    os.chmod(directory, 0o700)
    path = directory / f"{request_id}.json"
    safe = {
        "request_id": request_id,
        "question": _visible(payload.get("question")),
        "draft": _visible(payload.get("draft")),
        "synthesis": _visible(payload.get("synthesis")),
        "published": _visible(payload.get("published")),
        "draft_reason": payload.get("draft_reason"),
        "synthesis_reason": payload.get("synthesis_reason"),
        "shadow": bool(payload.get("shadow")),
        "draft_report": _public_report(payload.get("draft_report")),
        "synthesis_report": _public_report(payload.get("synthesis_report")),
    }
    flags = os.O_CREAT | os.O_EXCL | os.O_WRONLY | getattr(os, "O_NOFOLLOW", 0)
    try:
        descriptor = os.open(path, flags, 0o600)
    except OSError:
        return None
    with os.fdopen(descriptor, "w", encoding="utf-8") as handle:
        json.dump(safe, handle, ensure_ascii=False, indent=2)
    return path


def _visible(value: object) -> str:
    text = value if isinstance(value, str) else ""
    return REASONING.sub("", text)


def _chat_safe(value: object) -> str:
    text = _visible(value) or "—"
    text = text.replace("[[cite:", "[cite:")
    return PUBLISHED_MARKER.sub(lambda match: f"[{match.group(1)}]", text)


def _public_report(report: dict | None) -> dict | None:
    if not report:
        return None
    cleaned = {key: report[key] for key in (
        "raw", "normalized", "recognized", "findings", "can_shadow_publish") if key in report}
    if "raw" in cleaned:
        cleaned["raw"] = _visible(cleaned["raw"])
    if "normalized" in cleaned:
        cleaned["normalized"] = _visible(cleaned["normalized"])
    return cleaned


def _finding(rule: str, token: str, excerpt: str, offset: int, detail: str | None = None) -> dict:
    character = excerpt[offset] if excerpt and 0 <= offset < len(excerpt) else (token[:1] if token else "")
    item = {"rule": rule, "token": token, "character": character, "offset": offset, "excerpt": excerpt[:240]}
    if detail:
        item["detail"] = detail
    return item
