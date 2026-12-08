# API de chat Sapios

`POST /chat` reçoit un historique JSON et renvoie la réponse complète dans
`{"response":"…"}`. `POST /chat/stream` reçoit le même historique et renvoie
les fragments progressivement en SSE (`Content-Type: text/event-stream`).

## Essayer en local

Avec Ollama démarré et le modèle configuré disponible, lancer
`.venv/bin/python -m uvicorn app.main:app --host 127.0.0.1 --port 18000` depuis `ai-service`, puis lancer cette commande.

```sh
curl -N -i http://127.0.0.1:18000/chat/stream \
  -H 'Content-Type: application/json' \
  -H 'Accept: text/event-stream' \
  --data '{"messages":[{"role":"user","content":"Explique brièvement la diversification."}]}'
```

`-N` affiche les fragments dès leur réception.

## Contrat SSE

Chaque événement contient une ligne `event:`, une ligne `data:` avec un objet
JSON, puis une ligne vide. Une réponse réussie commence avec le statut HTTP
`200`. Exemple :

```text
event: delta
data: {"text": "Diversifier, c’est "}

event: delta
data: {"text": "répartir ses investissements."}

event: done
data: {}

```

- `delta` contient le fragment dans `text`. Concaténer ces valeurs dans l’ordre,
  espaces et sauts de ligne compris. Un fragment peut contenir plusieurs mots.
- `done` indique la fin normale. Il peut arriver directement si le modèle
  termine sans texte visible.
- `error` termine le flux après son ouverture. Son objet contient un champ
  `status` numérique et un champ `detail` générique, par exemple
  `{"status":504,"detail":"Chat generation timed out"}`. Le statut HTTP
  reste `200`. Le texte déjà reçu constitue une réponse partielle.

Avant l’ouverture du flux, l’API répond en JSON avec `422` pour une requête
invalide ou un dernier message trop volumineux, `503` pour une erreur de connexion à Ollama, `504` pour un délai
dépassé ou `500` pour une autre erreur.

Pour l’intégration web, utiliser `fetch` avec un corps JSON et lire
`response.body` si la réponse est en SSE. Un bloc lu sur le réseau peut
contenir plusieurs événements ou une fraction d’événement. Décoder en UTF-8
progressivement et accumuler jusqu’à la ligne vide avant de parser le JSON.
Considérer une fermeture sans `done` ni `error` comme une interruption.
Un `AbortController` permet d’annuler une requête depuis le navigateur.

## Délai et limites

`LLM_TIMEOUT_SECONDS` vaut 60 secondes par défaut. Pour `POST /chat`,
il limite la génération entière. Pour `POST /chat/stream`, il limite
l’attente du premier fragment de texte et l’inactivité entre deux fragments.
`LLM_STREAM_MAX_SECONDS` plafonne la durée totale du flux à 300 secondes
par défaut. Régler le délai Spring au-dessus de ce plafond. La déconnexion annule la lecture côté microservice.
L’arrêt du calcul côté Ollama dépend du serveur.

Les deux routes demandent explicitement à Ollama de désactiver le raisonnement
et transmettent uniquement le texte de la réponse. Utiliser une version d’Ollama qui prend en charge
l’option `think` du modèle configuré. Le point d’accès ne lance aucun
heartbeat et ne propose aucune reprise de flux. Un client lent peut
accumuler temporairement des fragments en mémoire, et un proxy peut retarder
leur livraison s’il met la réponse en tampon.

## Diagnostic et métriques

`GET /health` vérifie uniquement que FastAPI répond. `GET /ready` interroge
Ollama avec le modèle configuré, sans générer de texte. Il renvoie `200 ready`,
ou `503` avec `ollama_unavailable` ou `model_unavailable`. Un modèle installé
peut encore avoir besoin d’être chargé en mémoire lors de la première génération.

Les logs Uvicorn de niveau INFO contiennent une ligne JSON par génération.
`ttft_ms` mesure le temps avant le premier fragment de texte dans FastAPI.
`context_utf16_units` compte le texte reçu, hors prompt système et gabarit.
`prompt_tokens` et `generated_tokens` proviennent uniquement des compteurs
Ollama. `estimated_prompt_tokens` donne le comptage Hugging Face pour le
prompt retenu et `selected_messages` donne le nombre de messages utilisateur
et assistant transmis. `prompt_token_delta` vaut le compte Ollama moins
l’estimation quand les deux valeurs sont disponibles. `tokens_per_second` utilise `eval_count / eval_duration`. Les valeurs
indisponibles, notamment après annulation, restent nulles. Le temps au premier
fragment reste également nul sur la route JSON, qui reçoit la réponse complète.
La file SSE contient au maximum 16 fragments, avec un fragment supplémentaire
éventuellement tenu par le producteur. Une déconnexion ferme la réponse HTTP
Ollama, même quand le producteur attend de la place dans la file. Le plafond total
de génération ferme aussi la lecture Ollama pendant cette attente.

```json
{"event":"ai_generation","service":"fastapi","request_id":"50000000-0000-4000-8000-000000000001","streaming":true,"input_messages":1,"context_utf16_units":10,"ttft_ms":255.1,"duration_ms":682.4,"outcome":"completed","error_code":null,"provider_completion_reason":"stop","estimated_prompt_tokens":298,"selected_messages":1,"prompt_token_delta":0,"prompt_tokens":298,"generated_tokens":8,"tokens_per_second":20.0,"token_source":"ollama"}
```

Valeurs d’illustration. Aucun contenu, prompt, jeton d’authentification
ni identifiant de compte ou de conversation n’est inclus.


## Budget de contexte Qwen3

| Variable | Défaut | Rôle |
| --- | ---: | --- |
| `LLM_CONTEXT_WINDOW` | 8192 | Fenêtre demandée à Ollama via `num_ctx` |
| `LLM_MAX_OUTPUT_TOKENS` | 1024 | Réserve de génération et limite Ollama `num_predict` |
| `LLM_CONTEXT_SAFETY_TOKENS` | 64 | Marge pour un écart de comptage |

Le prompt complet dispose de **7 104 tokens** avec ces valeurs. FastAPI
compte le prompt système, le contenu, les marqueurs de rôle et l’amorce
de génération selon le gabarit texte d’Ollama pour `qwen3:8b`. Les deux routes
utilisent le gabarit Non-Thinking. Le comptage inclut les marqueurs propres à
ce mode.

Spring conserve la sélection autorisée en base, avec un maximum de 20
messages candidats par défaut. FastAPI garde le message utilisateur le plus
récent entier et retient les tours précédents complets tant qu’ils tiennent
dans le budget. La sélection concerne uniquement le prompt envoyé au modèle.
Les messages déjà persistés restent dans la conversation. Une requête dont
le dernier tour dépasse le budget reçoit HTTP 422 avant tout appel à Ollama.
Sur le flux Spring, le même cas donne un événement `error` avec
`retryable: false` et le code `CONTEXT_BUDGET_EXCEEDED`.

Le tokenizer Hugging Face Qwen3 est chargé une fois par processus au premier
chat. Seul `tokenizer.json` est téléchargé, depuis une révision fixée. Pour
précharger le cache de la machine, exécuter depuis `ai-service` avec le même
compte et le même `HF_HOME` qu’Uvicorn.

```sh
.venv/bin/python -c 'from app.core.config import settings; from app.services.context_service import ContextService; ContextService(settings).tokenizer'
```

`HF_HUB_OFFLINE=1` permet ensuite d’utiliser le cache local. `GET /ready`
contrôle Ollama et le modèle. Le préchargement vérifie séparément le tokenizer.
Le gabarit et la marge ont été validés pour `qwen3:8b`. Refaire la comparaison
des compteurs avant de changer de modèle, de gabarit ou de version Ollama.
[Tokenizer Qwen3](https://huggingface.co/Qwen/Qwen3-8B)
[Compteurs Ollama](https://docs.ollama.com/api/chat)

### Mesures locales

Apple M2 Pro, 16 Go, Ollama 0.40.19 et `qwen3:8b` Q4_K_M.
Un appel à la fois avec du texte synthétique multilingue et une consigne de
réponse courte. Chaque ligne représente un appel. Les valeurs dépendent du
chargement du modèle, du cache et de la charge de la machine.

| Fenêtre | Cas | Tokens estimés / Ollama | Premier fragment | Total |
| ---: | --- | ---: | ---: | ---: |
| 4096 | SSE court, démarrage à froid | 545 / 545 | 14,53 s | 14,58 s |
| 4096 | SSE, sept anciens tours proposés | 2633 / 2633 | 10,31 s | 10,38 s |
| 8192 | SSE court, après changement de fenêtre | 545 / 545 | 11,07 s | 11,16 s |
| 8192 | SSE court répété | 545 / 545 | 0,057 s | 0,103 s |
| 8192 | SSE, sept anciens tours proposés | 6809 / 6809 | 34,31 s | 34,65 s |
| 8192 | SSE, quatorze anciens tours proposés | 6813 / 6813 | 35,96 s | 36,02 s |
| 8192 | JSON court, historique avec raisonnement par défaut | 539 / 539 | — | 33,00 s |

Ollama a confirmé une fenêtre effective de 8 192 et a rapporté 5,68 Go
d’allocation, contre 5,59 Go à 4 096. Le mode JSON a consommé 657 tokens
de génération, raisonnement inclus, à 20,5 tokens/s. Les sorties SSE
n’ont produit que deux tokens chacune. Ces essais caractérisent surtout
la latence et le comptage du prompt. Ils ne mesurent ni le débit soutenu
ni la pression mémoire lors de requêtes concurrentes. L’écart de comptage
était nul dans ces sept essais. La marge de 64 tokens reste une précaution
face aux différences possibles de rendu et de version.

Avec le fichier déjà téléchargé, le chargement du tokenizer a pris 211 ms.
Sur 20 préparations par cas, le temps médian de sélection et de comptage
était de 0,63 ms pour 545 tokens et de 25,37 ms pour 6 813 tokens.

## Évaluation locale

Le [guide d’évaluation](app/evaluations/README.md) décrit le jeu de référence,
le runner local et la revue des réponses.

## Traçage LangSmith en local

Les routes `/chat` et `/chat/stream` prennent en charge le traçage LangChain
avec le SDK LangSmith déjà installé. Le traçage est désactivé par défaut.
Pour l’activer dans un environnement local autorisé, injecter
`LANGSMITH_API_KEY` depuis un gestionnaire de secrets ou l’environnement
du processus, puis ajouter ces réglages à `ai-service/.env`.

```dotenv
LANGSMITH_TRACING=true
LANGSMITH_ENDPOINT=https://api.smith.langchain.com
LANGSMITH_AGENT_ID=sapio-ai
LANGSMITH_AGENT_ENVIRONMENT=local
```

Démarrer FastAPI depuis `ai-service`. Un `.env` local ignoré peut aussi
contenir la clé. Garder la clé hors des commandes, logs et fichiers suivis.
Préférer le réglage de traçage dans le fichier local du service à un export
global partagé avec les processus d’évaluation.

Dans LangSmith, ouvrir l’agent `sapio-ai` et l’environnement `local`.
Effectuer une requête synthétique et comparer son en-tête `X-Request-ID`
à la métadonnée `request_id`. La métadonnée `route` distingue les deux
points d’entrée. L’envoi asynchrone peut retarder l’apparition des traces.
Sans clé utilisable ou si l’envoi échoue, la génération continue.

Les entrées, sorties, modèles de prompt sérialisés, pièces jointes et
détails d’erreur sont masqués. Les traces restent utiles pour suivre la
structure, la durée et les échecs. Les futures opérations LangChain ou
fonctions `@traceable` exécutées dans ce contexte pourront produire des
sous-traces. La télémétrie locale reste la référence pour les métriques
exposées par Sapio AI.

## Calculateurs financiers

Les deux routes enregistrent les cinq calculateurs autorisés. Le modèle propose
un appel et des arguments. Le service valide le nom et le schéma, exécute la
fonction et associe chaque réponse à son `tool_call_id`. La limite par défaut
est de trois tours d’exécution d’outils et cinq appels au total par requête,
réglables via `LLM_MAX_TOOL_ROUNDS` et `LLM_MAX_TOOL_CALLS`. La dernière
inférence peut conclure sans appeler d’outil. Les doublons interrompent la
boucle. Les erreurs d’outil sont renvoyées au modèle sous forme de codes.

| Outil | Usage |
| --- | --- |
| `calculate_percentage_growth` | Montant après une variation connue |
| `calculate_percentage_change` | Variation totale entre deux valeurs |
| `calculate_compound_growth` | Montant pour un taux annuel et une durée connus |
| `calculate_cagr` | Taux annuel équivalent entre deux valeurs |
| `calculate_roi` | Rendement total par rapport au coût initial, à partir de la valeur nette finale |

Le taux `12` représente 12 %. Les calculs utilisent Decimal avec 50 chiffres
de précision de travail et un arrondi half-even à deux décimales pour les
montants et quatre pour les pourcentages. Les outils bornent les montants,
les taux, les durées, la taille et la précision des paramètres ainsi que le
résultat. Les valeurs sont des hypothèses ou des données fournies. Le
service ne valide pas leur provenance ni l’intention qu’un modèle a déduite.

Après une exécution réussie, les nombres affichés sont rendus depuis la
sortie déterministe, dans l’unité de départ ou en pourcentage. Le texte
intermédiaire du modèle est écarté. Une demande incomplète peut entraîner
une clarification. Le filtre de demandes explicites d’achat ou de vente
couvre des formulations courantes. La politique V2 reste nécessaire pour
les formulations indirectes et le contrôle sémantique exhaustif demeure
une condition de mise en production.

Le gabarit Qwen3 d’Ollama injecte les schémas dans le système et sérialise
les appels assistant en `<tool_call>` et les résultats en
`<tool_response>`. Le budget conserve un suffixe de conversation et réserve
de la place pour les schémas, le bloc d’instructions et les enveloppes.
Les tours d’outils restent groupés. Ils sont pris en compte avant chaque
nouvelle inférence et le service arrête la boucle si la réserve est
insuffisante. Cette estimation est conservative pour le gabarit testé,
avec une fenêtre de 8 192 et un plafond de 1 024 pour chaque inférence.

En SSE, tous les fragments d’un tour sont mis en tampon jusqu’à ce que sa
nature soit connue. Seuls les fragments de la réponse finale, ou le résultat
calculé, sont émis selon le contrat `delta` / `done` / `error` existant.
Le délai au premier fragment augmente, y compris pour les réponses sans
outil. La boucle reste soumise au délai de premier texte et au plafond
SSE. Les outils et inférences héritent du contexte de trace LangSmith
local lorsque celui-ci est configuré. Les journaux d’exécution contiennent
les noms autorisés, statuts, durées et compteurs agrégés, sans paramètres
ni montants.
