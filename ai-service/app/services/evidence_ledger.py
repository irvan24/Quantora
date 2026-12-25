"""Bounded evidence records for persistence. Snapshots follow source storage rights."""

from app.core.telemetry import GenerationMetrics
from app.services.citations import _citation_text

_RANK = {"retrieved": 0, "in_context": 1, "cited": 2}


def snapshot_allowed(metadata: dict) -> bool:
    """SEC HTML filing excerpts may be stored. Indexed chunks stay referenced. Parallel is metadata-only."""
    if metadata.get("provider") == "parallel" or metadata.get("type") in {"indexed_document", "financial_data"}:
        return False
    return metadata.get("sourceId") == "sec-edgar" and metadata.get("type") == "sec_filing_document"


def record(metrics: GenerationMetrics, evidence_id: str, role: str, metadata: dict, *,
           snapshot: str | None = None, retrieval_score: float | None = None,
           rerank_score: float | None = None, relevance: str | None = None) -> None:
    if not evidence_id or role not in _RANK:
        return
    current = metrics.evidence_ledger.get(evidence_id)
    if current and _RANK[current["role"]] > _RANK[role]:
        role = current["role"]
        snapshot = current.get("snapshot") or snapshot
        retrieval_score = current.get("retrievalScore") if retrieval_score is None else retrieval_score
        rerank_score = current.get("rerankScore") if rerank_score is None else rerank_score
        relevance = current.get("relevance") or relevance
    passage = metadata.get("passage") or {}
    allowed = snapshot_allowed(metadata)
    text = " ".join((snapshot or "").split())[:1400] if allowed and snapshot else None
    metrics.evidence_ledger[evidence_id] = {
        "evidenceId": evidence_id,
        "role": role,
        "sourceId": metadata.get("sourceId"),
        "sourceName": metadata.get("sourceName"),
        "provider": metadata.get("provider"),
        "type": metadata.get("type"),
        "title": metadata.get("title"),
        "url": metadata.get("url"),
        "ticker": metadata.get("ticker"),
        "company": metadata.get("company"),
        "section": _citation_text(passage.get("section") or metadata.get("section"), 220),
        "page": passage.get("page"),
        "publicationDate": metadata.get("publicationDate"),
        "fiscalPeriod": metadata.get("fiscalPeriod"),
        "documentIdentifier": metadata.get("documentIdentifier"),
        "chunkId": passage.get("chunkId"),
        "documentVersion": passage.get("documentVersion"),
        "snapshot": text,
        "snapshotAllowed": allowed,
        "relevance": (relevance[:280] if relevance else None),
        "retrievalScore": retrieval_score,
        "rerankScore": rerank_score,
        "citationNumber": current["citationNumber"] if current else None,
    }


def mark_cited(metrics: GenerationMetrics, evidence_id: str, number: int) -> None:
    item = metrics.evidence_ledger.get(evidence_id)
    if item:
        item["role"] = "cited"
        item["citationNumber"] = number
        item["relevance"] = item.get("relevance") or f"Cited in the answer as [{number}]."


def export(metrics: GenerationMetrics) -> list[dict]:
    rows = list(metrics.evidence_ledger.values())
    rows.sort(key=lambda item: (-_RANK[item["role"]], item.get("citationNumber") or 99, item["evidenceId"]))
    published = []
    for item in rows[:24]:
        published.append({key: value for key, value in item.items() if value is not None})
    return published
