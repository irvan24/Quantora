"""Language for local chat replies; no model call is needed."""

import re
import unicodedata

FRENCH = set("comment moi le la du qui qu est ce programmation ecris écris donne raconte quel fais crée peux voudrais en de recette apprendre aide bonjour bonsoir salut merci je tu vous mon mes quel quelle combien quoi suis peux donne explique analyse calcule comparez avec entre des les une est dans cours chiffre affaires précédent précédente année aujourd risques obligation pour sans".split())
ENGLISH = set("hi hello hey thanks i you your what when where which how the a an is are can could should explain calculate define price revenue last previous year with and".split())


def chat_language(messages, *, default: str | None = "en") -> str | None:
    for message in reversed(messages):
        if message.role != "user":
            continue
        words = re.findall(r"[^\W\d_]+", unicodedata.normalize("NFC", message.content).casefold())
        french = sum(word in FRENCH or bool(re.search("[àâçéèêëîïôùûüœ]", word)) for word in words)
        english = sum(word in ENGLISH for word in words)
        if french != english:
            return "fr" if french > english else "en"
    return default
