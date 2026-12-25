"""Public web research plan: category, freshness, and bounded follow-up calls."""

from __future__ import annotations

import re
from datetime import date

from app.services.domain import FOLLOWUP as DOMAIN_FOLLOWUP, REFERENCE, normalize
from app.services.evidence_routing import FOLLOWUP, MACRO, NEWS, NON_ISSUER_WORDS, PROPER_NAME, UNRESOLVED
from app.services.trusted_sources import Category
from app.tools.web_search import WEB_CALL_LIMITS, public_url

POLICY = re.compile(
    r"\b(?:fomc|federal reserve|fed funds|ecb|bce|interest rates?|taux directeur|monetary policy|"
    r"politique mon[eé]taire)\b", re.I)
REGULATION = re.compile(
    r"\b(?:sec rule|regulation|r[eé]glementation|amf|mifid|disclosure rule)\b", re.I)
TAX = re.compile(r"\b(?:tax(?:ation)?|imp[oô]t|withholding|tva|vat)\b", re.I)
FRANCE = re.compile(r"\b(?:france|french|fran[cç]ais|insee|amf)\b", re.I)
EUROPE = re.compile(r"\b(?:euro(?:pean)?(?:\s+union)?|eu|ecb|bce|europe)\b", re.I)
UNITED_STATES = re.compile(r"\b(?:united states|u\.s\.a?|usa|american|federal reserve|bea|fred|sec)\b", re.I)
US_CODE = re.compile(r"\bUS\b")
PRIOR_WEB_ID = re.compile(r"^web:[0-9a-f]{24}$")
PRIOR_ASK = re.compile(
    r"\b(?:sources?|citations?|passages?|excerpts?|extraits?|preuves?|documents?)\b|\[(?:E)?[1-9]\d?\]|#sapio-cite",
    re.I,
)
TOKEN = re.compile(r"[a-zA-ZÀ-ÿ]{3,}")
THIN_EXCERPT = 80
STOP = frozenset({
    "that", "this", "with", "from", "what", "when", "where", "which", "have", "been",
    "latest", "current", "about", "their", "there", "would", "could", "should",
    "dans", "pour", "avec", "quel", "quelle", "quels", "quelles", "dernier", "actuelle",
})
QUESTION_NAMES = frozenset({
    "What", "Which", "Who", "How", "Why", "When", "Where", "Compare", "Give", "Find",
    "Search", "Explain", "Please", "Can", "Could", "Would", "Should", "Does", "Did",
    "The", "This", "That", "These", "Those", "Latest", "Current",
    "Quels", "Quelle", "Quelles", "Quel", "Quoi", "Comment", "Pourquoi", "Combien",
    "Comparez", "Comparer", "Donne", "Donnez", "Explique", "Expliquez", "Peux",
    "Voici", "Dans", "Pour", "Avec", "Les", "Des", "Une", "Cette", "Cet",
})


def web_category(question: str) -> Category:
    text = question or ""
    if POLICY.search(text):
        return Category.MONETARY_POLICY
    if MACRO.search(text):
        return Category.MACRO
    if TAX.search(text):
        return Category.TAX
    if REGULATION.search(text):
        return Category.REGULATION
    if NEWS.search(text):
        return Category.NEWS
    return Category.DISCLOSURES


def web_jurisdiction(question: str) -> str | None:
    text = question or ""
    if FRANCE.search(text):
        return "FR"
    if EUROPE.search(text):
        return "EU"
    if UNITED_STATES.search(text) or US_CODE.search(text):
        return "US"
    return None


def search_args(question: str, *, complementary: bool = False, category: Category | None = None) -> dict:
    objective = " ".join((question or "").split())[:240] or "official public financial source"
    chosen = category or web_category(question)
    queries = [objective]
    if complementary:
        hint = {
            Category.MACRO: "latest official statistical release",
            Category.MONETARY_POLICY: "latest official monetary policy decision",
            Category.REGULATION: "latest official regulatory publication",
            Category.TAX: "latest official tax guidance",
            Category.NEWS: "latest official announcement",
            Category.STATEMENTS: "latest official filing publication",
        }.get(chosen, "latest official publication")
        queries.append(f"{objective} {hint}"[:240])
    args = {"objective": objective, "queries": queries[:3], "category": chosen.value}
    if jurisdiction := web_jurisdiction(question):
        args["jurisdiction"] = jurisdiction
    return args


def excerpt_text(item: dict) -> str:
    if item.get("_excerpt"):
        return str(item["_excerpt"]).strip()
    excerpts = item.get("excerpts") or []
    return " ".join(str(part) for part in excerpts if part).strip()


def thin_web_evidence(items: list[dict]) -> bool:
    usable = [excerpt_text(item) for item in items if excerpt_text(item)]
    return not usable or max(len(text) for text in usable) < THIN_EXCERPT


def rank_key(item: dict, source_rank: int = 0) -> tuple:
    published = item.get("publication_date") or item.get("publicationDate")
    try:
        stamp = date.fromisoformat(str(published)[:10]).toordinal() if published else 0
    except ValueError:
        stamp = 0
    attachment = item.get("document_type") == "sec_filing_attachment" or item.get("documentType") == "sec_filing_attachment"
    return (source_rank, -stamp, attachment)


def best_extract_target(discovered: dict[str, dict]) -> dict | None:
    ranked = sorted(discovered.values(), key=lambda item: rank_key(item))
    return next((item for item in ranked if item.get("evidence_id") and item.get("canonical_url")), None)


def seed_prior_sources(state, prior_evidence: list[dict]) -> None:
    if state is None:
        return
    for item in prior_evidence or ():
        evidence_id, url = item.get("evidenceId"), item.get("url")
        if item.get("provider") != "parallel" or not isinstance(evidence_id, str) or not PRIOR_WEB_ID.fullmatch(evidence_id):
            continue
        destination = public_url(url) if isinstance(url, str) else None
        if destination is None:
            continue
        state.discovered.setdefault(evidence_id, {
            "evidence_id": evidence_id,
            "canonical_url": destination[0],
            "url": url,
            "title": item.get("title") or destination[1],
            "source_id": destination[1],
            "publication_date": item.get("publicationDate"),
            "excerpts": [],
        })


def _tokens(text: str) -> set[str]:
    return {token.casefold() for token in TOKEN.findall(text or "") if token.casefold() not in STOP}


def _issuers(text: str) -> set[str]:
    return {name.casefold() for name in PROPER_NAME.findall(text or "")
            if name not in NON_ISSUER_WORDS and name not in QUESTION_NAMES}


def prior_evidence_relevant(question: str, prior_evidence: list[dict], previous_user: str = "") -> bool:
    """Reuse last-turn snapshots only when the current question still depends on them."""
    if not prior_evidence:
        return False
    text = question or ""
    asked_issuers = _issuers(text)
    previous_issuers = _issuers(previous_user)
    identity = " ".join(
        str(item.get(key) or "")
        for item in prior_evidence
        for key in ("title", "url", "section", "documentIdentifier")
    )
    known_issuers = previous_issuers | _issuers(identity)
    # A newly named company is a subject change even if an older filing mentions that name.
    if asked_issuers and previous_issuers and asked_issuers.isdisjoint(previous_issuers):
        return False
    if asked_issuers and asked_issuers.isdisjoint(known_issuers):
        return False
    if (PRIOR_ASK.search(text) or FOLLOWUP.search(text) or UNRESOLVED.search(text)
            or DOMAIN_FOLLOWUP.fullmatch(normalize(text)) or REFERENCE.search(text)):
        return True
    known = _tokens(previous_user) | _tokens(identity)
    return bool(_tokens(text) & known)


def prior_web_relevant(question: str, discovered: dict[str, dict]) -> bool:
    if not discovered:
        return False
    text = question or ""
    if PRIOR_ASK.search(text) or FOLLOWUP.search(text) or UNRESOLVED.search(text):
        return True
    asked = {token.casefold() for token in TOKEN.findall(text) if token.casefold() not in STOP}
    known = set()
    for item in discovered.values():
        known.update(token.casefold() for token in TOKEN.findall(f"{item.get('title') or ''} {item.get('canonical_url') or ''}")
                     if token.casefold() not in STOP)
    return bool(asked & known)


def needed_web_calls(question: str, state, *, searched: bool, extracted: bool, private_evidence: bool,
                     document_thin: bool = False, primary_attempted: bool = False,
                     reuse_prior: bool = False) -> list[dict]:
    if state is None or private_evidence:
        return []
    visible = list(state.evidence.values()) or [
        item for item in state.discovered.values() if excerpt_text(item)
    ]
    thin = thin_web_evidence(visible)
    if searched and not extracted and state.calls["web_extract"] < WEB_CALL_LIMITS["web_extract"] and thin:
        target = best_extract_target(state.discovered)
        if target:
            return [{"name": "web_extract", "id": "follow-up-extract", "args": {
                "evidence_id": target["evidence_id"], "objective": (question or "")[:240],
            }}]
    if (reuse_prior and not searched and not extracted and state.discovered
            and state.calls["web_extract"] < WEB_CALL_LIMITS["web_extract"] and thin):
        target = best_extract_target(state.discovered)
        if target:
            return [{"name": "web_extract", "id": "reuse-prior-extract", "args": {
                "evidence_id": target["evidence_id"], "objective": (question or "")[:240],
            }}]
    if searched and thin and state.calls["web_search"] < WEB_CALL_LIMITS["web_search"]:
        return [{"name": "web_search", "id": "follow-up-web", "args": search_args(question, complementary=True)}]
    if (document_thin and primary_attempted and not searched
            and state.calls["web_search"] < WEB_CALL_LIMITS["web_search"]):
        return [{"name": "web_search", "id": "complementary-web", "args": search_args(question)}]
    return []
