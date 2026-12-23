"""Canonical listing identifiers for tool arguments, independent of user or model spelling."""

import re

# Exchange/ticker decorations Nova and users prepend. Not venue validation.
_PREFIX = re.compile(
    r"^(?:\$|ticker:|(?:nasdaq|nyse|amex|otc|cboe|tsx|lse|xlon|xnas|xnys|bats):)",
    re.I,
)
_SYMBOL = re.compile(r"^[A-Z0-9][A-Z0-9.-]{0,19}$")


def listing_symbol(raw: object) -> str | None:
    """Return a provider ticker, or None when the value is not a listing symbol (e.g. a company name)."""
    if not isinstance(raw, str):
        return None
    text = raw.strip()
    for _ in range(4):
        nxt = _PREFIX.sub("", text).strip()
        if nxt == text:
            break
        text = nxt
    text = text.lstrip("$").strip().upper()
    if not text or not _SYMBOL.fullmatch(text):
        return None
    return text
