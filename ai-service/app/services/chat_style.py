"""Small, deterministic cues for response form, independent of evidence routing."""

import re

SENTENCE_COUNT = re.compile(
    r"\b(?:in|en)\s+(one|two|three|une|deux|trois|[1-3])\s+(?:sentences?|phrases?)\b", re.I
)
SHORT = re.compile(
    r"\b(?:bri[eè]vement|rapidement|en bref|en quelques mots|réponse courte|"
    r"short (?:answer|version|(?:historical )?overview)|brief(?:ly| answer| explanation| overview)?)\b", re.I
)
BEGINNER = re.compile(
    r"\b(?:je débute|je suis débutant[e]?|n['’]ai rien compris|n['’]y comprends? rien|je (?:ne )?comprends? (?:plus |toujours )?(?:rien|pas)|"
    r"plus simplement|simplement|beginner|new to (?:finance|investing)|"
    r"didn['’]t (?:get|understand)|i['’]m lost|simpler|plain (?:language|english))\b", re.I
)
DETAILED = re.compile(
    r"\b(?:en détail|approfondi[e]?|de façon détaillée|detailed|in depth|in-depth|technical detail)\b", re.I
)
INFORMAL = re.compile(r"\b(?:tu|toi|ton|ta|tes|peux-tu|explique[- ]moi|donne[- ]moi)\b", re.I)
FORMAL = re.compile(r"\b(?:vous|votre|vos|pourriez-vous|pouvez-vous)\b", re.I)
ADDRESS_REQUEST = re.compile(r"\b(tutoie|vouvoie)(?:z)?[- ]moi\b", re.I)
NUMBERS = {"one": 1, "two": 2, "three": 3, "une": 1, "deux": 2, "trois": 3}

VALUATION = re.compile(r"\b(?:ebitda|ebit|p/e|ev/|free cash flow yield|discounted cash flow)\b", re.I)
FIXED_INCOME = re.compile(r"\b(?:duration|convexit[eéy]|credit spread|écart de crédit)\b", re.I)
MARGINS = re.compile(r"\b(?:profitability|rentabilité|marges?|margins?)\b", re.I)


def metric_guidance(question: str) -> str:
    """Supply financial identities only when their metric family is in the request."""
    statements = []
    if VALUATION.search(question):
        statements.append(
            "Keep a multiple and what it leaves out separate. EV/EBITDA uses enterprise value and earnings "
            "before interest, tax, depreciation and amortization. Interest expense does not reduce EBITDA. "
            "Capital expenditure affects cash flow and is not subtracted in EBITDA. Do not infer the direction "
            "of a multiple without both inputs. In a hypothetical comparison, give the inputs needed to verify it."
        )
    if FIXED_INCOME.search(question):
        statements.append(
            "Distinguish Macaulay duration (weighted timing of cash flows) from modified duration "
            "(first-order price sensitivity to yield). Convexity captures curvature, not a linear relationship. "
            "For a simple fixed-rate bond keep cash flows and other factors fixed in a rate illustration. "
            "A credit spread can move independently of benchmark rates."
        )
    if MARGINS.search(question):
        statements.append(
            "Use revenue as the denominator of a profit margin. Gross profit is revenue minus direct "
            "cost of sales. Operating profit and net income include different expenses. "
            "Do not use the same label for the profit amount and the margin percentage."
        )
    return "\n# FINANCIAL CONSISTENCY\n" + "\n".join(statements) if statements else ""


def chat_guidance(messages, language: str | None, *, pedagogical: bool = True) -> str:
    turns = [message.content for message in messages if message.role == "user"]
    if not turns:
        return ""
    question = turns[-1]
    instructions = []
    if language == "en":
        instructions.append("Write the whole answer in English, including headings and any refusal.")
    elif language == "fr":
        # Keep the first established form of address until the user asks to change it.
        address = next((match[1].casefold() for text in reversed(turns)
                        if (match := ADDRESS_REQUEST.search(text))), None)
        if address:
            informal = address == "tutoie"
        else:
            signal = next((match for text in turns if (match := re.search(
                f"{INFORMAL.pattern}|{FORMAL.pattern}", text, re.I))), None)
            informal = bool(signal and INFORMAL.fullmatch(signal[0]))
        instructions.append("Reply in French. Use tu throughout if addressing the user." if informal else
                            "Reply in French. Use vous throughout if addressing the user.")
    sentence_count = SENTENCE_COUNT.search(question)
    brief = SHORT.search(question)
    if sentence_count:
        value = sentence_count[1].casefold()
        count = int(NUMBERS.get(value, value))
        unit = "sentence" if count == 1 else "sentences"
        instructions.append(f"Use exactly {count} {unit} in one plain paragraph. No heading or offer.")
    elif brief:
        instructions.append("Answer in at most two short sentences, in plain words. No list of categories, heading or offer.")
    if not sentence_count and not brief:
        instructions.append("If you use a heading, list, table, quote or bold text, write each Markdown block on its own line.")
    if DETAILED.search(question):
        if not (sentence_count or brief):
            instructions.append("Develop the requested mechanisms and limitations in enough detail to answer the question.")
    elif pedagogical:
        latest_level = next((text for text in reversed(turns) if BEGINNER.search(text) or DETAILED.search(text)), "")
        if BEGINNER.search(latest_level):
            instructions.append("The user needs a simpler explanation. Teach one idea at a time using familiar words. "
                                "Use one concrete example of the financial idea itself, without an analogy or metaphor. "
                                "Say what can go wrong in that example. Stop after three short sentences. "
                                "Skip lists of products and general advice.")
    return "\n# RESPONSE FORM\n" + "\n".join(instructions) if instructions else ""
