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
invalide, `503` pour une erreur de connexion à Ollama, `504` pour un délai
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

Le flux demande à Ollama de désactiver le raisonnement et transmet les champs
de texte uniquement. Utiliser une version d’Ollama qui prend en charge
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
Ollama. `tokens_per_second` utilise `eval_count / eval_duration`. Les valeurs
indisponibles, notamment après annulation, restent nulles. Le temps au premier
fragment reste également nul sur la route JSON, qui reçoit la réponse complète.
La file SSE contient au maximum 16 fragments, avec un fragment supplémentaire
éventuellement tenu par le producteur. Une déconnexion ferme la réponse HTTP
Ollama, même quand le producteur attend de la place dans la file. Le plafond total
de génération ferme aussi la lecture Ollama pendant cette attente.

```json
{"event":"ai_generation","service":"fastapi","request_id":"50000000-0000-4000-8000-000000000001","streaming":true,"input_messages":1,"context_utf16_units":10,"ttft_ms":255.1,"duration_ms":682.4,"outcome":"completed","error_code":null,"provider_completion_reason":"stop","prompt_tokens":298,"generated_tokens":8,"tokens_per_second":20.0,"token_source":"ollama"}
```

Valeurs d’illustration. Aucun contenu, prompt, jeton d’authentification
ni identifiant de compte ou de conversation n’est inclus.


## Étude du budget de contexte

Mesure locale avec Ollama 0.40.19 et `qwen3:8b` GGUF Q4_K_M. Le serveur
rapporte une fenêtre active de **4 096 tokens** et une allocation d’environ
**5,59 Go**. Le modèle annonce 40 960 dans ses métadonnées GGUF. Le service
fixe la température à 0,3 et demande `think=false` sur le flux SSE. Le code
ne fixe ni `num_ctx` ni `num_predict`.

Deux requêtes directes à Ollama avec le même court message anglais,
`think=false` et une sortie limitée à un token pour la mesure, ont donné
**19 tokens d’entrée sans prompt système** et **298 avec**. Le surcoût
mesuré est **279 tokens**, gabarit inclus. Pour cet exemple, 3 798 positions
restent arithmétiquement sur 4 096. Le système actuel ne garantit aucune
réserve de sortie. L’historique, le gabarit, la taille du message courant
et la gestion de la fenêtre par Ollama influencent le budget réel.
[Documentation des compteurs Ollama](https://docs.ollama.com/api/chat)

Spring conserve jusqu’à 20 messages récents, dans un budget de 24 000
unités UTF-16. Il garde le message courant, écarte les messages anciens
et retire les réponses assistant orphelines en tête. Ollama peut encore
écarter des messages anciens pour faire tenir le prompt et conserve les
messages système et le dernier message dans sa logique de construction.
L’ordre de troncature exact du binaire local reste à instrumenter.
[Construction du prompt Ollama](https://github.com/ollama/ollama/blob/main/server/prompt.go)

Pour la future tâche, garder Spring responsable de la sélection autorisée
en base. Laisser Python compter le prompt rendu avec le tokenizer et le
gabarit du modèle, réserver une sortie explicite et retirer des tours
complets jusqu’à respecter la fenêtre. Un premier essai à 4 096 tokens
avec une réserve de sortie de 512–768 tokens est un point de départ à
mesurer. Le tokenizer Qwen via Hugging Face est simple à prototyper si
son gabarit est comparé à celui d’Ollama. Le vocabulaire GGUF via llama.cpp
offre une autre piste. Un compteur par caractère peut servir d’estimation
conservatrice, et les compteurs Ollama servent à mesurer après génération.
[Tokenizer Qwen3](https://huggingface.co/Qwen/Qwen3-8B)
[Tokenizer et gabarit llama.cpp](https://github.com/ggml-org/llama.cpp/blob/master/tools/server/README.md#post-tokenize-tokenize-a-given-text)

Sur un Mac Apple Silicon de 16 Go, le cache KV et les services partagent
la mémoire avec le système. En F16, avec les dimensions GGUF observées
(36 couches, 8 têtes KV, 128 dimensions pour K et V), l’ordre de grandeur
du cache par génération est 576 Mio à 4 096, 1 152 Mio à 8 192 et 2 304 Mio
à 16 384 tokens. Ce sont des estimations hors buffers et parallélisme.
Une fenêtre plus grande augmente surtout la mémoire allouée. Un prompt
réellement plus long augmente aussi le temps de préparation. Mesurer
pression mémoire, swap, placement GPU, délai au premier fragment et débit
avec une seule génération avant de retenir 8 192. Aucune augmentation
de fenêtre ou stratégie de troncature n’a été appliquée.
[Contexte et mémoire Ollama](https://docs.ollama.com/context-length)
[Cache KV et parallélisme Ollama](https://docs.ollama.com/faq)
