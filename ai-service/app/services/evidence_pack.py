"""Fit retrieved passages into a token budget without dropping a usable hit."""

from __future__ import annotations

import re
import unicodedata

COVER = re.compile(
    r"securities and exchange commission|commission file number|exact name of registrant|"
    r"indicate by check mark|table of contents|form 10-k\b|cautionary note regarding forward-looking|"
    r"annual report pursuant to section",
    re.I,
)
SENTENCE = re.compile(r"(?<=[.!?])\s+")
TOKEN = re.compile(r"[a-z0-9]{3,}")
GLOSS = (
    ("risque", "risk"), ("chiffre", "revenue"), ("vente", "sales"), ("liquidite", "liquidity"),
    ("tresorerie", "cash"), ("marge", "margin"), ("marges", "margin"), ("demande", "demand"),
    ("approvisionnement", "supply"), ("concurrence", "competition"), ("trafic", "traffic"),
    ("trafic", "guest"), ("traffic", "guest"),
    ("volume", "volume"), ("comparable", "comparable"), ("rachat", "repurchase"),
)


def fold(text: str) -> str:
    folded = unicodedata.normalize("NFKD", (text or "").casefold())
    return "".join(char for char in folded if unicodedata.category(char) != "Mn")


def bilingual_query(query: str) -> str:
    folded = fold(query)
    extra = []
    for french, english in GLOSS:
        if french in folded and english not in folded:
            extra.append(english)
        elif english in folded and french not in folded:
            extra.append(french)
    return (query + " " + " ".join(extra)).strip() if extra else query


def boilerplate(text: str) -> bool:
    sample = (text or "").strip()
    if not sample:
        return True
    if len(sample) < 32 and not FIGURE.search(sample):
        return True
    return bool(COVER.search(sample[:280]))


def fingerprint(text: str) -> str:
    return " ".join(fold(text).split())


def terms(question: str) -> tuple[str, ...]:
    return tuple(dict.fromkeys(TOKEN.findall(fold(bilingual_query(question)))))


def coverage_score(text: str, question_terms: tuple[str, ...]) -> int:
    haystack = fold(text)
    return sum(1 for term in question_terms if term in haystack)


FIGURE = re.compile(r"\d")


def shorten(text: str, fits) -> str:
    """Keep sentences in order, then a figure sentence, without cutting inside a number."""
    cleaned = (text or "").strip()
    if not cleaned or fits(cleaned):
        return cleaned
    sentences = [part.strip() for part in SENTENCE.split(cleaned) if part.strip()]
    kept = []
    for sentence in sentences:
        candidate = " ".join([*kept, sentence]).strip()
        if fits(candidate):
            kept.append(sentence)
            continue
        if FIGURE.search(sentence):
            prefix = _fit_prefix(sentence, fits, " ".join(kept))
            added = prefix[len(" ".join(kept)):].strip() if kept else prefix
            if added:
                kept.append(added)
                break
            if not any(FIGURE.search(part) for part in kept):
                figure_only = _fit_prefix(sentence, fits)
                if figure_only:
                    return figure_only
        if kept:
            continue
    if kept and fits(" ".join(kept)):
        return " ".join(kept)
    if any(FIGURE.search(part) for part in sentences) and not any(FIGURE.search(part) for part in kept):
        for sentence in sentences:
            if FIGURE.search(sentence):
                figure_only = _fit_prefix(sentence, fits)
                if figure_only:
                    return figure_only
    lines = [line.rstrip() for line in cleaned.splitlines() if line.strip()]
    kept_lines = []
    for line in lines:
        candidate = "\n".join([*kept_lines, line]).strip()
        if kept_lines and not fits(candidate):
            break
        if not fits(candidate) and not kept_lines:
            return _fit_prefix(line, fits)
        kept_lines.append(line)
    return "\n".join(kept_lines)


def _figure_run(words: list[str], index: int) -> int:
    """Return the end index of a space-separated figure such as 159 400 000."""
    end = index
    while end < len(words) and FIGURE.search(words[end]) and all(char.isdigit() or char in ".,%$" for char in words[end]):
        end += 1
    return max(end, index + 1)


def _fit_prefix(text: str, fits, stem: str = "") -> str:
    """Keep a prefix that ends on a whole token, never inside a figure."""
    words = text.split()
    prefix = stem.split() if stem else []
    index = 0
    while index < len(words):
        run_end = _figure_run(words, index) if FIGURE.search(words[index]) else index + 1
        chunk = words[index:run_end]
        trial = " ".join([*prefix, *chunk])
        if fits(trial):
            prefix.extend(chunk)
            index = run_end
            continue
        if FIGURE.search(words[index]):
            break
        word = words[index]
        low, high, best = 1, len(word), " ".join(prefix)
        while low <= high:
            mid = (low + high) // 2
            candidate = (" ".join(prefix) + " " + word[:mid]).strip()
            if fits(candidate) and not FIGURE.search(word[:mid]):
                best = candidate
                low = mid + 1
            else:
                high = mid - 1
        return best
    return " ".join(prefix)


def select_passages(items: list[dict], question: str, *, text_key: str = "excerpt") -> list[dict]:
    """Drop boilerplate and duplicates, then prefer coverage of distinct question terms."""
    question_terms = terms(question)
    ranked = []
    seen = set()
    for index, item in enumerate(items):
        text = item.get(text_key) or item.get("content") or ""
        if boilerplate(text):
            continue
        key = fingerprint(text)
        if not key or key in seen:
            continue
        seen.add(key)
        ranked.append((coverage_score(text, question_terms), -index, item))
    ranked.sort(reverse=True)
    selected = []
    covered = set()
    leftovers = []
    for score, _, item in ranked:
        text = item.get(text_key) or item.get("content") or ""
        hit_terms = {term for term in question_terms if term in fold(text)}
        if hit_terms - covered:
            selected.append(item)
            covered |= hit_terms
        else:
            leftovers.append(item)
    return selected + leftovers
