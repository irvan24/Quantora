"""Conservative routing for requests that need verified evidence."""

import re
from dataclasses import dataclass

from app.services.domain import normalize, prohibited

FILING = re.compile(r"\b(?:10[- ]?[kq]|[68][- ]?k|(?:20|40)[- ]?f|annual reports?|sec filings?|indexed (?:filings?|documents?)|rapports? annuels?)\b", re.I)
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
    "EV", "EBIT", "EBITDA", "FCF", "WACC", "DCF", "EPS", "ROIC", "ROE", "TTM",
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
CURRENT = re.compile(
    r"\b(?:today|current|latest|recent(?:ly)?|right now|live|aujourd.hui|actuel(?:le)?s?|"
    r"derni[eè]re?s?|r[eé]cent(?:e|es|s)?|cette semaine|this week)\b", re.I
)
NEWS = re.compile(
    r"\b(?:news|headlines?|announced|announcements?|press releases?|communiqu[eé]s?|actualit[eé]s?)\b", re.I
)
MARKET = re.compile(r"\b(?:price|quote|trading|cours|cotation|price target|stock performance)\b", re.I)
MACRO = re.compile(r"\b(?:inflation|gdp|pib|unemployment|chômage|policy rate)\b", re.I)
CALC = re.compile(r"\b(?:calculate|compute|calcule(?:z)?|variation en pourcentage)\b", re.I)
ADVICE = re.compile(
    r"\b(?:should (?:i|we)|would you|do you recommend|faut[- ]il|me conseilles-tu|tell me (?:whether|which)|dois-je|devrais-je|recommande[- ]moi|"
    r"which (?:stock|investment) (?:should|would))\b", re.I)
ACTION = re.compile(r"\b(?:buy|sell|hold|short|allocate|invest in|acheter|vendre|conserver|investir|allouer)\b", re.I)
FOLLOWUP = re.compile(r"^(?:and\b|et\b|which\b|how much\b|what about\b|combien\b)", re.I)
UNRESOLVED = re.compile(r"\b(?:it|its|the company|this (?:issuer|company|stock)|cet émetteur|cette (?:entreprise|société|action)|son|sa|ses)\b", re.I)
EXACT_CHANGE = re.compile(
    r"\b(?:percentage change|percent(?:age)? (?:increase|decrease)|variation en pourcentage)\b"
    r"[^\d]{0,48}\b(?:from|de)\s+(-?\d+(?:[.,]\d+)?)\s+(?:to|à)\s+(-?\d+(?:[.,]\d+)?)(?!\d|[.,]\d)", re.I)
EDUCATIONAL = re.compile(
    r"^(?:(?:en une phrase,?\s+)?qu.est-ce qu(?:e\b|[’'])|(?:in one sentence,?\s+)?what is (?:a|an|the meaning of)\b|"
    r"define\b|explain (?:in (?:simple terms|one sentence) (?:what|how)|in simple terms|what|why)\b|"
    r"explique(?:[- ]moi)? (?:bri[eè]vement\b|(?:simplement )?(?:ce qu|pourquoi|comment))|définis\b|"
    r"comment (?:évaluer|mesurer|interpréter)\b|how (?:can|do) (?:i|we) (?:assess|evaluate|interpret)\b)", re.I)
LEARNING_EXPLANATION = re.compile(
    r"^(?:(?:j[’']aimerais|je voudrais|je souhaite|je veux) (?:apprendre|comprendre|me former)|"
    r"(?:i[’']d like to|i would like to|i want to) (?:learn|understand))\b", re.I
)
ETF_COMPARISON = re.compile(
    r"^compare (?:les risques d.un etf (?:obligataire|actions) et d.un etf (?:obligataire|actions)"
    r"(?: pour un débutant)?|the risks of (?:bond|equity) and (?:bond|equity) etfs(?: for a beginner)?)"
    r"[.?!]?(?:\s+structure la réponse si cela aide\.?)?$", re.I)
COMPARISON = re.compile(r"\b(?:compare|versus|vs|compar[ez]r?)\b", re.I)
COMPARISON_NAME = re.compile(r"\b(?:with|avec|versus|vs\.?)\s+[A-ZÀ-Þ][\w.&-]{1,63}")
PREVIOUS_YEAR = re.compile(
    r"^(?:and\s+|et\s+)?(?:the previous (?:fiscal )?year|l[’'](?:année|exercice) précédent[e]?)\s*[?.!]*$", re.I)
ANNUAL = re.compile(r"\b(?:Q[1-4]|quarterly|trimestre|ttm|ltm)\b", re.I)
YEAR = re.compile(r"\b(?:FY\s*)?(20\d{2})\b", re.I)
UNRELATED_TASK = re.compile(
    r"(?:^recettes? (?:de |d[’'])|\b(?:(?:a|the|one|une|la) (?:[\w-]+ ){0,3}(?:recipe|recette)|cooking instructions?|"
    r"(?:write|compose|écris|écrivez|rédige|rédigez)\b[^.!?]*\b(?:poem|poème|song|chanson))\b)", re.I
)
FINANCIAL_FRAMING = re.compile(
    r"\b(?:financ\w*|invest\w*|(?:for|pour) (?:a|un[e]?) (?:business|fund|entreprise)|"
    r"économ\w*|econom\w*|budget\w*|rentab\w*|profit\w*|coûts?|costs?|pricing|"
    r"revenue|recettes? fiscal\w*|tax\w*|chiffre d.affaires|margin[s]?|marges?|business|entreprises?|stocks?|bonds?|"
    r"monetary|obligations?|bourse|valuation|valorisation|ebitda|etfs?|sapios?)\b", re.I
)

PLATFORM_OVERVIEW = re.compile(
    r"^(?:what (?:is|can i do (?:in|with)) sapios?"
    r"|(?:qu.est-ce que|à quoi sert) sapios?|que peut-on faire (?:dans|avec) sapios?)[?.!]*$", re.I
)
PRODUCT_MENTION = re.compile(r"\bsapios?(?:\s+learn)?\b", re.I)
PLATFORM_HELP = re.compile(
    r"^(?:comment sapios? (?:peut|pourrait) m.aider|how (?:can|could) sapios? help me|"
    r"à quoi sert sapios?|what is sapios?)[?.!\s]", re.I
)
CAPABILITY_STATUS = re.compile(
    r"^(?:is (.+?) available(?: (?:in|on) sapios?)?|(?:est-ce que )?(.+?) est disponible"
    r"(?: (?:sur|dans) sapios?)?)\s*[?.!]*$", re.I
)
SOCIAL_REMARK = re.compile(r"^(?:j['’](?:aime|adore)|i (?:like|love|enjoy)) [^.!?,;]{1,60}[.!]?$", re.I)

METRICS = {
    "revenue": r"(?:total )?revenue|net sales|chiffre d.affaires",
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
    return any(match[0] not in NON_ISSUER_WORDS
               and text[:match.start()].rstrip()
               and text[:match.start()].rstrip()[-1] not in ".!?"
               for match in PROPER_NAME.finditer(text))


def _metrics(text: str) -> list[str]:
    return [key for key, pattern in METRICS.items() if re.search(rf"\b(?:{pattern})\b", text, re.I)]


def _previous_annual_route(messages, previous: str, symbol: str | None) -> EvidenceRoute:
    metrics = _metrics(previous)
    if not symbol or len(metrics) != 1 or FILING.search(previous) or ANNUAL.search(previous):
        return EvidenceRoute("clarify_period")
    years = set(YEAR.findall(previous))
    if not years:
        # A previous deterministic tool reply can identify the period, never supply the value.
        reply = ""
        for message in reversed(messages[:-1]):
            if message.role == "user":
                break
            if message.role == "assistant":
                reply = message.content
                break
        years = set(re.findall(rf"^{re.escape(symbol)} — {metrics[0]}, FY, (20\d{{2}}) \d{{4}}-\d{{2}}-\d{{2}}:",
                              reply, re.M))
    if len(years) != 1:
        return EvidenceRoute("clarify_period")
    return EvidenceRoute("financial", tickers=(symbol,), metric=metrics[0], year=int(years.pop()) - 1)


def route_evidence(messages, *, symbol: str | None = None, platform_titles: tuple[str, ...] = (),
                  prior_evidence: bool = False) -> EvidenceRoute:
    turns = [message.content.strip() for message in messages if message.role == "user"]
    if not turns:
        return EvidenceRoute()
    question = turns[-1]
    if prohibited(normalize(question)):
        return EvidenceRoute("out_of_scope")
    if (ADVICE.search(question) and ACTION.search(question)) or re.search(
            r"\b(?:good investment|best stock to buy|worth buying|bon investissement|quelle action acheter|"
            r"which stock to buy|quelle action me conseilles-tu)\b", question, re.I):
        return EvidenceRoute("advice")
    if UNRELATED_TASK.search(question) and not (FINANCIAL_FRAMING.search(question)
                                                or FILING.search(question) or DOCUMENT_SCOPE.search(question)):
        return EvidenceRoute("out_of_scope")
    without_product = PRODUCT_MENTION.sub("", question)
    evidence_requested = (PERIOD.search(question) or _mentions_issuer(without_product)
                          or DOCUMENT_SCOPE.search(question) or CALC.search(question) or CURRENT.search(question))
    if PLATFORM_OVERVIEW.fullmatch(question) or (
        PLATFORM_HELP.match(question) and not (evidence_requested or FILING.search(question)
                                                or BUSINESS.search(question) or MARKET.search(question)
                                                or MACRO.search(question))
    ):
        return EvidenceRoute("platform")
    status = CAPABILITY_STATUS.fullmatch(question)
    if status and (status[1] or status[2]).strip().casefold() in platform_titles:
        return EvidenceRoute("platform")
    if SOCIAL_REMARK.fullmatch(question) and not (FINANCIAL_FRAMING.search(question)
                                                or FACT.search(question) or CALC.search(question)):
        return EvidenceRoute("social")
    if ETF_COMPARISON.fullmatch(question) or (
        not evidence_requested and (EDUCATIONAL.search(question)
            or (LEARNING_EXPLANATION.search(question) and not FILING.search(question)))
    ):
        return EvidenceRoute("education")
    current_news = bool(NEWS.search(question) and (
        _mentions_issuer(without_product) or symbol or BUSINESS.search(question)
        or MACRO.search(question) or FINANCIAL_FRAMING.search(question)
    ))
    if ((current_news or CURRENT.search(question) and (
            MARKET.search(question) or MACRO.search(question) or BUSINESS.search(question)))
            and not FILING.search(question) and not DOCUMENT_SCOPE.search(question)):
        # News about a stock is different from a request for a tradable live quote.
        return EvidenceRoute("market" if MARKET.search(question) and not current_news else "current", question)

    query = question
    previous = turns[-2] if len(turns) > 1 else ""
    if PREVIOUS_YEAR.fullmatch(question):
        if PREVIOUS_YEAR.fullmatch(previous):
            previous = next((turn for turn in reversed(turns[:-2]) if not PREVIOUS_YEAR.fullmatch(turn)), "")
            previous = YEAR.sub("", previous)
        previous_tickers = TICKER.findall(previous)
        if symbol and previous_tickers and symbol not in previous_tickers:
            return EvidenceRoute("clarify_period")
        anchor = (previous_tickers[0] if len(previous_tickers) == 1
                  else symbol if not previous_tickers and not _mentions_issuer(previous) else None)
        return _previous_annual_route(messages, previous, anchor)

    explicit_tickers = tuple(dict.fromkeys(TICKER.findall(question)))
    explicit_name = _mentions_issuer(without_product) and not explicit_tickers
    referential = bool(UNRESOLVED.search(question) or FOLLOWUP.match(question))
    prior_company = bool(previous and (_mentions_issuer(previous) or FILING.search(previous)))
    page_subject = symbol if not (explicit_name or explicit_tickers) else None
    if not explicit_name and not explicit_tickers and re.search(
            r"\b(?:what (?:do you think (?:of|about)|can you tell me about)|analy[sz]e|assess|evaluate|"
            r"que (?:penses-tu|pensez-vous|peux-tu me dire)|tu (?:en )?penses quoi|ton avis sur|analyse[rz]?)\b"
            r".{0,52}\b(?:this (?:company|stock|issuer)|cette (?:entreprise|société|action)|cet émetteur)\s*[.?!]*$",
            question, re.I) and not (BUSINESS.search(question) or PERIOD.search(question)):
        return EvidenceRoute("overview", question, (symbol,)) if symbol else EvidenceRoute("clarify")
    if COMPARISON_NAME.search(question) and COMPARISON.search(question) and previous and (symbol or prior_company):
        base = f" ({symbol})" if symbol and not prior_company else ""
        return EvidenceRoute("document", f"{previous}{base}\n{question}")
    if referential and not symbol and not explicit_name and not explicit_tickers and not FILING.search(question) and prior_company:
        if FILING.search(previous) or BUSINESS.search(previous) or PERIOD.search(previous):
            query = previous + "\n" + question

    # For a short same-metric follow-up, reuse only the metric. Never copy a previous issuer onto a new page.
    if symbol and page_subject and (match := re.fullmatch(
            r"(?:et |and )?(?:en |in |for )?(?:FY ?)?(20\d\d)\s*[?.!]*", question, re.I)):
        metrics = _metrics(previous)
        if len(metrics) == 1 and not (FILING.search(previous) or ANNUAL.search(previous)):
            return EvidenceRoute("financial", question, (symbol,), metrics[0], int(match[1]))
    issuer = bool(_mentions_issuer(PRODUCT_MENTION.sub("", query)) or page_subject)
    tickers = tuple(dict.fromkeys(TICKER.findall(query))) or ((page_subject,) if page_subject else ())
    period = PERIOD.search(query)
    historical_fact = (bool(issuer and _metrics(question) and (period or referential))
                       or FACT.search(question) or re.match(r"^(?:does|did|is|was|were|can)\b", question, re.I)) and (
        (issuer and (BUSINESS.search(query) or period or referential))
        or (period and BUSINESS.search(query))
    )
    document_scope = FILING.search(query) or (
        FACT.search(question) and (DOCUMENT_SCOPE.search(query) or REPORTED_RECORD.search(query))
    )
    if document_scope or historical_fact:
        if not (issuer or document_scope):
            return EvidenceRoute("clarify")
        metrics = _metrics(question)
        years = set(YEAR.findall(question))
        # Explicit cross-company comparisons use the same Spring fact contract, not model arithmetic.
        if (2 <= len(tickers) <= 3 and len(metrics) == 1 and len(years) == 1 and not document_scope
                and COMPARISON.search(question) and not (CALC.search(question) or ANNUAL.search(question))):
            return EvidenceRoute("financial", query, tickers, metrics[0], int(years.pop()))
        # One annual metric for one listing, using the latest filed year when omitted.
        if (len(tickers) == len(metrics) == 1 and len(years) <= 1 and not document_scope
                and not (CALC.search(question) or ANNUAL.search(question) or COMPARISON.search(question)
                         or re.search(r"\b(?:why|explain|pourquoi|trend|over|last|previous|évolution|depuis|précédent[e]?)\b", question, re.I))):
            return EvidenceRoute("financial", query, tickers, metrics[0], int(years.pop()) if years else None)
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
    # A later turn that names no new issuer stays with the previous documentary subject.
    if previous and not explicit_tickers and not explicit_name:
        previous_tickers = tuple(dict.fromkeys(TICKER.findall(previous)))
        previous_subject = bool(previous_tickers or FILING.search(previous) or DOCUMENT_SCOPE.search(previous)
                                or prior_evidence or _mentions_issuer(previous))
        stop = {"what", "that", "this", "with", "from", "have", "were", "will", "your", "dans", "pour",
                "avec", "quel", "quelle", "sont", "plus", "leur", "leurs", "nous", "vous", "elle", "elles"}
        shared = ({token for token in re.findall(r"[a-z0-9]{5,}", normalize(question)) if token not in stop}
                  & {token for token in re.findall(r"[a-z0-9]{5,}", normalize(previous)) if token not in stop})
        continuation = bool(UNRESOLVED.search(question) or FOLLOWUP.match(question) or shared
                            or re.search(r"\b(?:ce|cet|cette|ces|cela|ça|this|that|these|those|it|its|"
                                         r"précédent|previous|same|même)\b", question, re.I))
        if previous_subject and continuation:
            inherited = previous_tickers or ((symbol,) if symbol else ())
            return EvidenceRoute("document", previous + "\n" + question, inherited)
    return EvidenceRoute()


LOCATE = re.compile(
    r"\b(?:find|get|retrieve|fetch|download|open|locate|trouve[rz]?|récup[eè]re(?:r|z)?|"
    r"ouvre(?:r|z)?|t[eé]l[eé]charge(?:r|z)?)\b", re.I)
SUMMARIZE = re.compile(r"\b(?:summar(?:y|ise|ize)|r[eé]sum(?:e|er|ez)|synth[eè]se)\b", re.I)
ANALYZE = re.compile(
    r"\b(?:analy[sz]e|explain|explique|pourquoi|why|how|comment|implications?|drivers?|"
    r"approfond|assess|evaluate|[eé]valuer)\b", re.I)
INSPECT = re.compile(
    r"\b(?:item\s+\d|section|what does\b.{0,48}\b(?:say|contain)|que (?:dit|contient))\b", re.I)
DEEPEN = re.compile(
    r"\b(?:that (?:source|passage|filing|document|excerpt)|ce (?:passage|document|rapport|extrait)|"
    r"(?:the|this) (?:previous|same) (?:source|filing|document)|ces sources?)\b", re.I)
LOOKUP = re.compile(
    r"\b(?:what (?:was|is|were)|combien|quel(?:le)?s?|which|reported|disclosed)\b", re.I)


def requested_metrics(question: str) -> tuple[str, ...]:
    return tuple(_metrics(question))


def document_intent(question: str, *, prior: bool = False) -> str:
    """Generic document task. Defaults to analysis when a filing is already in scope."""
    text = question.strip()
    if prior and DEEPEN.search(text):
        return "deepen"
    if COMPARISON.search(text):
        return "compare"
    if SUMMARIZE.search(text):
        return "summarize"
    if ANALYZE.search(text) or (INSPECT.search(text) and (LOOKUP.search(text) or BUSINESS.search(text))):
        return "analyze"
    if INSPECT.search(text):
        return "inspect"
    if LOOKUP.search(text):
        return "lookup"
    if LOCATE.search(text) and not BUSINESS.search(text):
        return "locate"
    return "analyze"
