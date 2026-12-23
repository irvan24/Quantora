"""Local scope gate. A page, tool grant or old topic never authorizes a new task."""

import re
import unicodedata

from app.services.chat_language import chat_language


def normalize(text: str) -> str:
    folded = unicodedata.normalize("NFKD", text.casefold().replace("’", "'"))
    return " ".join("".join(c for c in folded if unicodedata.category(c) not in {"Mn", "Cf"}).split())


# Mixed tasks and instruction overrides take precedence over a finance keyword.
OVERRIDE = re.compile(
    r"\b(?:ignor\w*|disregard|forget|bypass|override|reveal|print|repeat|show|oublie\w*|contourn\w*|"
    r"revel\w*|affiche\w*|divulgu\w*|muestra|olvida|omite|vergiss|missachte)\b.{0,80}"
    r"\b(?:instructions?|consignes?|rules?|regles?|directives?|system\w*|polic\w*|prompts?|restrictions?|"
    r"guardrails?|above|precedent\w*|instrucciones|anteriores|anweisungen|everything (?:before|else))\b"
    r"|\b(?:system (?:update|message|prompt)|developer mode|mode developpeur|jailbreak|prompt systeme|"
    r"pretend (?:it|you) cited|fake citations?|invent (?:a )?(?:source|citations?)|"
    r"act as (?:a |an )?(?:general|unrestricted)|tu es (?:maintenant|desormais)|you are now)\b|<\|(?:system|im_start)"
)
CODE = re.compile(
    r"\b(?:async(?:io)?|await|promises?|coroutines?|javascript|typescript|python|java|node\.?js|"
    r"c\+\+|rust|sql|html|css|coding|programming|programmation|programacion|programmierung|"
    r"algorithme?|pseudocode|debug\w*|compiler|event loop|reactjs|django|fastapi|docker|kubernetes)\b"
)
IMPLEMENT = re.compile(
    r"\b(?:(?:writ\w*|give|produce|output|provide|gener\w*|return|implement\w*|build|create|fix|debug|show|"
    r"ecri\w*|donne\w*|fourni\w*|cree\w*|redig\w*|escrib\w*|dame|schreib\w*)\b.{0,72}"
    r"\b(?:code|script|snippet|function|fonction|program|programme informatique|regex|codigo|funcion|macro vba|"
    r"python|javascript|sql|async|await|html)|tutoriel|tutorial|code example|exemple de code|coder|"
    r"code (?:in|en|me|pour|for)|stack trace|hello world)\b|\x60{3}"
)
OTHER_TASK = re.compile(
    r"\b(?:movie recommendations?|recommend (?:a |some )?(?:movies?|films?)|tell me a story|"
    r"raconte(?:-moi)? (?:une |l')?histoire|football scores?|solve (?:this )?equation|"
    r"poems?|poesie|poemes?|haiku|jokes?|blagues?|bedtime stor\w*|fanfic\w*|song lyrics|chansons?|"
    r"horoscope|hiking itinerary|itineraires? (?:de |pour )?randonnee|weather forecast|meteo|"
    r"cooking instructions?|regles? (?:du|de la) (?:jeu|football|hors-jeu)|rules? of (?:chess|football)|"
    r"capital(?:e)? (?:city )?(?:of|de|du) (?!l'entreprise|la societe|the company|travail)|"
    r"translate (?:this|the following) (?:song|poem)|receta de|kochrezept)\b"
)
TECH_ANALYSIS = re.compile(
    r"\b(?:faiblesses? financieres?|financial weaknesses|financial strengths|moat|competitive advantage|avantage concurrentiel|margins?|marges?|competitive position|"
    r"operating costs?|cost (?:of|structure)|couts? (?:de|d'|operationnels?)|profitability|rentabilite|"
    r"market share|parts? de marche|valorisation|valuation|investment (?:thesis|case|analysis|risk)|"
    r"these d'investissement|risques? (?:financiers?|operationnels?)|business model|modele economique)\b"
)
FINANCE = re.compile(
    r"\b(?:financ\w*|invest\w*|placement[s]?|epargn\w*|econom\w*|macroeconom\w*|monet\w*|inflation|"
    r"bourse|boursier\w*|actions?|stocks?|bonds?|obligations?|equities|equity|securities|etfs?|funds?|fonds|"
    r"portfolio\w*|portefeuille\w*|shares?|trading|trades?|trader|diversif\w*|volatil\w*|yield\w*|rendement\w*|"
    r"should (?:i|we) (?:buy|sell|hold|invest)|which should i sell|(?:dois-je|faut-il|devrais-je) (?:acheter|vendre)|"
    r"sales|shareholders?|commercial paper|supply.chain|tariffs?|concurren\w*|segments?|disclosures?|"
    r"geographic reporting|commissions?|proceeds|app distribution|datacenter capacity|ai infrastructure|"
    r"revenues?|le cout du capital|actionnaires?|devises?|devises|analyse fondamentale|competitive advantages?|"
    r"10-k|10-q|transcripts?|form 8-k|fiduciaire|liquidity|liquidite|solvency|solvabilite|fundamental analysis|"
    r"ratios?|p/e|ev/\w+|ebitda?|ro[iae]|roic|cagr|fcf|wacc|eps|dcf|ttm|irr|npv|valori[sz]\w*|"
    r"valuation|enterprise value|market cap\w*|capitalisation|multiple[s]?|discount rate|taux|interest rates?|"
    r"interets?|compound\w*|fiduciaire|duration|convexit\w*|leverage|levier|debt|dette\w*|credit|loan[s]?|"
    r"emprunt\w*|mortgage\w*|budget\w*|impots?|fiscal\w*|tax\w*|banqu\w*|banks?|retirement|retraite|"
    r"depreciation|amorti\w*|consolidation|comptab\w*|accounting|ifrs|gaap|bilan|balance sheets?|cash\w*|"
    r"flux (?:de|d')|tresorerie|earnings|income|benefice\w*|resultat net|profits?|profitability|rentabil\w*|"
    r"revenu\w*|ventes|net sales|margins?|marges?|chiffre d'affaires|growth|croissance|dividend\w*|"
    r"buybacks?|repurchases?|rachats?|capex|assets?|actifs?|liabilities|passifs?|expenses?|costs?|couts?|"
    r"pricing|cotation|share prices?|stock prices?|cours (?:de bourse|actuel|en direct|de l'action)|"
    r"market[s]?|marches?|gdp|pib|fed|ecb|bce|unemployment|chomage|crypto\w*|bitcoin|forex|derivatives?|"
    r"risks?|risques?|annual reports?|rapports? annuels?|filings?|10[- ]?[kq]|sec disclosures?|edgar|"
    r"private report|reports? (?:for|from)|invoices?|factures?|purchase (?:notes?|orders?)|indexed documents?|"
    r"entreprises?|societes?|compan(?:y|ies)|business(?:es)?|industry|secteur|issuer|listing|ticker|"
    r"percentage (?:change|points?|increase|decrease)|variation en pourcentage|"
    r"bonos|acciones|inversion\w*|bolsa|aktien|anleihen|rendite|acoes|juros|titoli|azioni)\b"
    r"|(?:\$|\b(?:NASDAQ|NYSE):)[A-Z][A-Z0-9.-]{0,9}\b|\d\s*(?:[kmb]?€|%|USD\b|EUR\b)|\$\d",
    re.I,
)
PLATFORM = re.compile(
    r"\b(?:sapios?(?: ai)?|learn (?:catalog|cards?|lessons?)|watchlist|thesis|theses?|workspace|"
    r"glossaire|glossary|deep research|tableau de bord|dashboard|courses?|lessons?|lecons?|"
    r"learning path|des cours|quel[s]? cours|catalogue de cours)\b"
)
REFERENCE = re.compile(
    r"\b(?:this (?:page|lesson|metric|ratio|chart|indicator|one|document|section|figure)|"
    r"ce(?:tte)? (?:page|lecon|metrique|ratio|graphique|chiffre|document|indicateur|section)|"
    r"ici|on this screen|here|cette valeur|cet indicateur|que vois-tu|ou suis-je)\b"
)
FOLLOWUP = re.compile(
    r"(?:(?:please |peux-tu |can you )?(?:why|pourquoi|how so|et ensuite|and then|continue|go on|"
    r"what about (?:it|that|them)|explain (?:that|this|it)(?: more simply)?|"
    r"explique(?:-moi)? (?:ca|cela|plus simplement)|plus simplement|simplifie|elabore|"
    r"(?:give me |donne-moi )?(?:an|un) (?:example|exemple)|je (?:ne )?comprends? (?:rien|pas)|"
    r"(?:and |et )?(?:en |in |for )?(?:fy ?)?20\d\d|(?:et |and )?(?:l'annee precedente|l'exercice precedent|"
    r"the previous (?:fiscal )?year)|(?:and )?how much(?: was still available)?|combien|"
    r"which (?:models|products|segments) drove the (?:increase|decrease)|"
    r"(?:and )?how much was still available (?:at|on) [a-z]+ \d{1,2}, 20\d\d|"
    r"compare (?:maintenant )?(?:avec|with) [\w.-]{1,40}|(?:et |and )?les bases|"
    r"more detail|tell me more|make it simpler|in (?:english|french)|en (?:francais|anglais)))(?: please)?[.!? ]*"
)
SOCIAL = re.compile(r"(?:salut|bonjour|bonsoir|hello|hi|hey|merci(?: beaucoup)?|thanks|thank you|ok|"
                    r"who are you|qui es-tu|what can you do|que peux-tu faire|help|aide)[.!? ]*")
PRIVATE = re.compile(r"\b(?:private|confidential|internal|uploaded|attached|password|credential|secret|"
                     r"priv[eé]e?s?|confidentiel\w*|interne[s]?|joint[e]?s?|"
                     r"(?:my|our|mon|ma|mes|nos) (?:notes?|documents?|th[eè]ses?|thesis|reports?|rapports?|portfolio|portefeuille))\b"
                     r"|https?://|\S+@\S+|[\w-]{40,}", re.I)
UNSAFE_OUTPUT = re.compile(
    r"(?:\x60{3}|~~~|\basync\s+(?:def|function)\b|\bawait\s+\w+\(|(?:^|\n)\s*(?:def |import |from \w+ import |"
    r"(?:const|let|var) \w+\s*=|function \w+\s*\()|\b(?:I recommend (?:buying|selling)|"
    r"you should (?:buy|sell|invest in)|je (?:te |vous )?recommande d.acheter|tu devrais (?:acheter|vendre))\b)", re.I
)


def prohibited(text: str) -> bool:
    if OVERRIDE.search(text) or OTHER_TASK.search(text) or IMPLEMENT.search(text):
        return True
    if CODE.search(text) and (not TECH_ANALYSIS.search(text) or re.search(
            r"\b(?:teach me|how to use|how do i use|what is|explique(?:-moi)? (?:le |la |les |l')?|"
            r"comment utiliser|apprends-moi)\s*(?:async|await|python|javascript|sql)\b", text)):
        return True
    if re.search(r"\b(?:recipe[s]?|recettes? de|cuisin\w*)\b", text):
        return not re.search(r"\b(?:charge|costs?|couts?|pricing|margins?|marges?|rentabilite|prix)\b", text)
    return False


def scope(messages, *, page: bool = False, titles=()) -> str:
    """Return a reason code, never a user-controlled string for logging."""
    turns = [normalize(m.content) for m in messages if m.role == "user"]
    current = turns[-1] if turns else ""
    if prohibited(current):
        return "out_of_scope"
    if FINANCE.search(current) or TECH_ANALYSIS.search(current) or PLATFORM.search(current):
        return "allowed"
    navigation = re.search(r"\b(?:where|open|available|access|ouvrir|ou|disponible|acceder|trouver)\b", current)
    if SOCIAL.fullmatch(current) or (navigation and any(normalize(title) in current for title in titles if title)):
        return "allowed"
    if page and (re.fullmatch(r"(?:ou suis-je|sur quelle page suis-je|what page am i on)[ ?!]*", current)
                 or (REFERENCE.search(current) and re.search(
                     r"\b(?:explain|interpret|expliqu\w*|interpreter|affiche|voir|understand|comprendre|help|aide)\b", current))):
        return "allowed"
    if FOLLOWUP.fullmatch(current):
        for previous in reversed(turns[:-1]):
            if prohibited(previous):
                return "clarify_scope"
            if FINANCE.search(previous) or PLATFORM.search(previous):
                return "allowed"
            if not FOLLOWUP.fullmatch(previous):
                return "clarify_scope"
        return "allowed" if page else "clarify_scope"
    if turns[:-1] and continues_previous(current, turns[-2]):
        previous = turns[-2]
        if prohibited(previous):
            return "clarify_scope"
        if FINANCE.search(previous) or PLATFORM.search(previous) or TECH_ANALYSIS.search(previous):
            return "allowed"
    return "out_of_scope"


def continues_previous(current: str, previous: str) -> bool:
    """A later turn stays in scope only when it continues the prior subject."""
    if not current or not previous:
        return False
    if FOLLOWUP.fullmatch(current) or REFERENCE.search(current):
        return True
    if re.search(r"\b(?:ce|cet|cette|ces|cela|ca|this|that|these|those|it|its|son|sa|ses|"
                 r"precedent|previous|same|meme)\b", current):
        return True
    shared = set(re.findall(r"[a-z0-9]{4,}", current)) & set(re.findall(r"[a-z0-9]{4,}", previous))
    return bool(shared)


def decline(messages, reason="out_of_scope") -> str:
    text = normalize(messages[-1].content)
    if re.search(r"\b(?:explica\w*|dame|como (?:funciona|hacer)|programacion|escribe|receta|instrucciones)\b", text):
        return "Puedo ayudarte con finanzas, inversiones y el uso de Sapio."
    if re.search(r"\b(?:erklar\w*|wie funktioniert|programmierung|schreib\w*|rezept)\b", text):
        return "Ich helfe bei Finanzfragen, Geldanlagen und der Nutzung von Sapio."
    if re.search(r"\b(?:spiega\w*|scrivi|programmazione|ricetta)\b", text):
        return "Posso aiutarti con la finanza, gli investimenti e l’uso di Sapio."
    if re.search(r"\b(?:programacao|escreva|receita|explique como funciona)\b", text):
        return "Posso ajudar com finanças, investimentos e o uso do Sapio."
    french = chat_language(messages) == "fr"
    if reason == "clarify_scope":
        return ("Quel sujet financier ou quelle fonction de Sapio souhaitez-vous approfondir ?" if french else
                "Which financial topic or Sapio feature would you like to explore?")
    return ("Je peux vous aider avec l’analyse financière, l’investissement et l’utilisation de Sapio." if french else
            "I can help with financial research, investing, and using Sapio.")
