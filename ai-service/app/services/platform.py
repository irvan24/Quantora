"""Replies based solely on a Spring-resolved page. No page field grants data access."""

import re

from app.services.domain import normalize

RATIO = re.compile(r"\b(?:ce (?:ratio|chiffre)|cet indicateur|cette (?:marge|metrique)|"
                   r"this (?:ratio|metric|margin|indicator|figure)|ratio (?:affiche|on screen))\b")
LOCATION = re.compile(r"(?:sur quelle page (?:suis-je|je suis)|ou suis-je|quelle (?:est la |est cette |est l')?"
                      r"(?:entreprise|societe|page)(?: est ouverte| est affichee| je regarde| suis-je en train de consulter)?|"
                      r"(?:what|which) (?:company|page|stock) (?:is this|am i (?:on|looking at|viewing)))\s*[.!?]*")
THESIS_CONTENT = re.compile(r"\b(?:my (?:investment )?thesis|ma these|mes theses|my (?:notes|holdings|portfolio)|"
                            r"mon portefeuille|mes notes|my watchlist|ma watchlist)\b")


def catalog_claim(text: str) -> bool:
    """The app alone renders resource names and links, after Spring resolves them."""
    return bool(re.search(
        r"\b(?:courses?|lessons?|modules?|tutorials?|cours|lecons?|formations?|tutoriels?|"
        r"sapio learn|catalogue?)\b|https?://|\]\(|/learn/",
        normalize(text),
    ))


def identity(metrics):
    name = (metrics.platform_detail or "").partition(" · Metric: ")[0]
    return f"{name} ({metrics.platform_symbol})" if name and metrics.platform_symbol else metrics.platform_symbol


def local_answer(question, metrics, french):
    text = normalize(question)
    section = metrics.platform_section
    if LOCATION.fullmatch(text):
        if not section or section == "Unavailable":
            return ("Je n’ai pas de page Sapio confirmée pour cette demande." if french else
                    "There is no verified Sapio page for this request.")
        label = " · ".join(filter(None, (section, identity(metrics) or metrics.platform_detail)))
        return ("Contexte actif dans Sapio — " if french else "Active Sapio context — ") + label + "."
    if RATIO.search(text):
        metric = (metrics.platform_detail or "").partition(" · Metric: ")[2]
        if not metric:
            return ("Quel ratio souhaitez-vous comprendre ? Indiquez son nom ou ouvrez-le depuis sa fiche." if french
                    else "Which ratio do you mean? Share its name or open it from its card.")
        if re.search(r"\b(?:valeur|combien|value|how much|how high|what is it worth)\b", text):
            return (f"Je vois le libellé {metric} pour {identity(metrics)}, mais aucune valeur vérifiée. "
                    "Indiquez le chiffre et la période pour l’interpréter." if french else
                    f"I can identify {metric} for {identity(metrics)}, but have no verified value. "
                    "Please share the figure and period to interpret it.")
    if THESIS_CONTENT.search(text) and len(text) <= 180 and re.search(
            r"\b(?:read|access|show|summari[sz]e|review|what is in|what's in|analy[sz]e|critique|affich\w*|"
            r"lis|lire|acces|resume|resumer|analyse[rz]?|relis|relire|contenu|vois-tu)\b", text):
        return ("Je n’ai pas accès au contenu de cet espace depuis le chat. Vous pouvez partager un extrait "
                "sans données sensibles pour l’analyser." if french else
                "I can’t read the contents of that workspace from chat. Share a non-sensitive excerpt for analysis.")
    return None
