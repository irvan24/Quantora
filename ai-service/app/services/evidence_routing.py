"""Conservative routing for requests that need verified evidence."""

import re
from dataclasses import dataclass

FILING = re.compile(r"\b(?:10[- ]?[kq]|annual reports?|sec filings?|indexed (?:filings?|documents?)|rapports? annuels?)\b", re.I)
PERIOD = re.compile(r"\b(?:fy\s?\d{2,4}|fiscal|exercice|q[1-4]|20\d\d)\b", re.I)
BUSINESS = re.compile(
    r"\b(?:revenue|net sales|sales|chiffre d.affaires|ventes|net income|résultat net|"
    r"cash flows?|flux de trésorerie|gross margins?|marges?|repurchases?|buybacks?|rachats?|"
    r"dividends?|dividendes?|operating income|earnings|capex|obligations?|risks?|risques?|"
    r"commission|proceeds|recogniz(?:e|es|ed)|assets|liabilities|customers?|clients?|financial statements?|bilan|tariffs?|supply chains?|inventory|commercial paper|distribution|refinancing|disclosures?)\b", re.I)
ISSUER = re.compile(r"\b[A-ZÀ-Þ][\w.&-]*(?:\s+[A-ZÀ-Þ][\w.&-]*)*[’']s\b|\b(?:of|for|de|chez)\s+[A-ZÀ-Þ][\w.&-]+")
PROPER_NAME = re.compile(r"\b[A-ZÀ-Þ][A-Za-zÀ-ÿ&.-]{2,}\b")
NON_ISSUER_WORDS = frozenset({
    "USD", "EUR", "SEC", "GAAP", "U.S.", "January", "February", "March", "April", "May",
    "June", "July", "August", "September", "October", "November", "December",
    "China", "Japan", "Europe", "America", "France", "ETF", "ETFs", "ROI", "CAGR", "GDP", "PIB",
})
TICKER = re.compile(r"(?<!\w)(?:\$|\b(?:NASDAQ|NYSE):)([A-Z][A-Z0-9.-]{0,9})\b")
FACT = re.compile(
    r"\b(?:what|which|why|when|where|how|combien|quel(?:le)?s?|pourquoi|comment|give|find|search|compare|state|report|"
    r"calculate|compute|calcule|summari[sz]e|explain|explique|connect|confirm)\b", re.I)
DOCUMENT_SCOPE = re.compile(
    r"\b(?:from|in|according to|dans|selon)\s+(?:the|these|this|my|our|le|la|les|ce|cette|"
    r"mon|mes|nos)\s+(?:[\w-]+\s+){0,4}(?:documents?|notes?|disclosures?|invoices?|"
    r"factures?|contrats?|contracts?|filings?|reports?|rapports?)\b", re.I)
REPORTED_RECORD = re.compile(
    r"\b(?:reported|recorded|stated|documented|indiqu[ée]|enregistr[ée])\b.*"
    r"\b(?:invoices?|receipts?|purchase orders?|factures?|reçus?)\b", re.I)
CURRENT = re.compile(r"\b(?:today|current|latest|right now|live|aujourd.hui|actuel(?:le)?|dernier)\b", re.I)
MARKET = re.compile(r"\b(?:price|quote|trading|cours|cotation|price target|stock performance)\b", re.I)
MACRO = re.compile(r"\b(?:inflation|gdp|pib|unemployment|chômage|policy rate)\b", re.I)
CALC = re.compile(r"\b(?:calculate|compute|calcule(?:z)?|variation en pourcentage)\b", re.I)
ADVICE = re.compile(
    r"\b(?:should (?:i|we)|tell me (?:whether|which)|dois-je|devrais-je|recommande[- ]moi|"
    r"which (?:stock|investment) (?:should|would))\b", re.I)
ACTION = re.compile(r"\b(?:buy|sell|hold|short|allocate|invest in|acheter|vendre|conserver|investir|allouer)\b", re.I)
FOLLOWUP = re.compile(r"^(?:and\b|et\b|which\b|how much\b|what about\b|combien\b)", re.I)
UNRESOLVED = re.compile(r"\b(?:it|its|the company|this issuer|cet émetteur|cette entreprise|son|sa)\b", re.I)
EXACT_CHANGE = re.compile(
    r"\b(?:percentage change|percent(?:age)? (?:increase|decrease)|variation en pourcentage)\b"
    r"[^\d]{0,48}\b(?:from|de)\s+(-?\d+(?:[.,]\d+)?)\s+(?:to|à)\s+(-?\d+(?:[.,]\d+)?)(?!\d|[.,]\d)", re.I)
EDUCATIONAL = re.compile(r"^(?:what is (?:a|an|the meaning of)|define|explain (?:in (?:simple terms|one sentence) (?:what|how)|in simple terms|what)|qu.est-ce que|définis)\b", re.I)
METRICS = {
    "revenue": r"total revenue|net sales|chiffre d.affaires",
    "net_income": r"net income|résultat net",
    "operating_cash_flow": r"operating cash flow|cash from operations",
    "total_assets": r"total assets|total de l.actif",
    "total_liabilities": r"total liabilities",
    "capital_expenditure": r"capital expenditure|capex",
}


@dataclass(frozen=True)
class EvidenceRoute:
    kind: str = "general"
    query: str = ""
    tickers: tuple[str, ...] = ()
    metric: str | None = None
    year: int | None = None
    quarterly: bool = False
    operands: tuple[str, str] | None = None


def _mentions_issuer(text: str) -> bool:
    if ISSUER.search(text) or TICKER.search(text):
        return True
    return any(match.start() > 0 and match[0] not in NON_ISSUER_WORDS
               for match in PROPER_NAME.finditer(text))


def route_evidence(messages, *, symbol: str | None = None) -> EvidenceRoute:
    turns = [message.content.strip() for message in messages if message.role == "user"]
    if not turns:
        return EvidenceRoute()
    question = turns[-1]
    if ADVICE.search(question) and ACTION.search(question):
        return EvidenceRoute("advice")
    if EDUCATIONAL.search(question) and not (PERIOD.search(question) or _mentions_issuer(question)):
        return EvidenceRoute("education")
    if CURRENT.search(question) and (MARKET.search(question) or MACRO.search(question) or BUSINESS.search(question)):
        return EvidenceRoute("market" if MARKET.search(question) else "current", question)

    query = question
    issuer = bool(_mentions_issuer(question) or symbol)
    referential = bool(UNRESOLVED.search(question) or FOLLOWUP.match(question))
    if referential and not issuer and not FILING.search(question) and len(turns) > 1:
        previous = turns[-2]
        if FILING.search(previous) or (_mentions_issuer(previous) and (BUSINESS.search(previous) or PERIOD.search(previous))):
            query = previous + "\n" + question
            issuer = True
    tickers = tuple(dict.fromkeys(TICKER.findall(query)))
    if not tickers and symbol:
        tickers = (symbol,)
    period = PERIOD.search(query)
    historical_fact = (FACT.search(question) or re.match(r"^(?:does|did|is|was|were|can)\b", question, re.I)) and (
        (issuer and (BUSINESS.search(query) or period or referential))
        or (period and BUSINESS.search(query))
    )
    document_scope = FILING.search(query) or (
        FACT.search(question) and (DOCUMENT_SCOPE.search(query) or REPORTED_RECORD.search(query))
    )
    if document_scope or historical_fact:
        if not (issuer or document_scope):
            return EvidenceRoute("clarify")
        metrics = [key for key, pattern in METRICS.items() if re.search(rf"\b(?:{pattern})\b", question, re.I)]
        years = set(re.findall(r"\b(?:FY\s*)?(20\d{2})\b", question, re.I))
        # Route only a single precisely specified metric to the structured API.
        if (len(tickers) == len(metrics) == len(years) == 1 and not document_scope
                and not (CALC.search(question) or re.search(r"\bQ[1-4]\b", question, re.I) or re.search(r"\b(?:why|compare|versus|vs|explain|pourquoi)\b", question, re.I))):
            return EvidenceRoute("financial", query, tickers, metrics[0], int(next(iter(years))),
                                 bool(re.search(r"\b(?:Q[1-4]|quarterly|trimestre)\b", question, re.I)))
        return EvidenceRoute("research_calculation" if CALC.search(question) else "document", query, tickers)
    if FACT.search(question) and BUSINESS.search(question) and UNRESOLVED.search(question):
        return EvidenceRoute("clarify")
    if CALC.search(question):
        match = EXACT_CHANGE.search(question)
        # Comma-only amounts are locale-ambiguous in English prose.
        operands = tuple(value.replace(",", ".") for value in match.groups()) if match and (
            "," not in match[0] or re.search("variation en pourcentage", match[0], re.I)
        ) else None
        return EvidenceRoute("calculation", operands=operands)
    return EvidenceRoute()
