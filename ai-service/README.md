# API de chat Sapios

`POST /chat` reçoit un historique JSON et renvoie la réponse complète dans
`{"response":"…"}`. `POST /chat/stream` reçoit le même historique et renvoie
les fragments progressivement en SSE (`Content-Type: text/event-stream`).

Le [bilan technique](../HANDOFF_AI.md) précise les règles de domaine, les tests et les limites.
Définir le même `SAPIO_CHAT_SERVICE_KEY` dans les deux services, y compris en local.
Les deux routes de chat exigent `X-Sapio-Service-Key`. Le loopback n’authentifie pas l’appelant.
Garder FastAPI hors du proxy public.
Un refus renvoie une réponse courte et `restricted: true` dans le JSON ou l’événement final SSE.
En SSE, les événements facultatifs `activity` indiquent les étapes. Seul le message final
validé porte les citations et les identifiants de cours.

## Essayer en local

Depuis `ai-service`, installez les dépendances dans l’environnement Python
existant, puis démarrez le service avec votre session SSO.

```sh
.venv/bin/python -m pip install -r requirements.txt
aws sso login --profile sapio-dev
LLM_MODEL=eu.amazon.nova-lite-v1:0 BEDROCK_REGION=eu-west-3 BEDROCK_AWS_PROFILE=sapio-dev \
  .venv/bin/python -m uvicorn app.main:app --host 127.0.0.1 --port 18000
```

En production, laisser `BEDROCK_AWS_PROFILE` vide et fournir un rôle IAM par
la chaîne de résolution standard de boto3. Le rôle doit pouvoir invoquer le
profil et ses modèles de destination. `/ready` utilise en plus
`bedrock:GetInferenceProfile` pour ce profil. Ollama reste nécessaire pour la
recherche documentaire lorsque les embeddings sont activés.

```sh
curl -fsS http://127.0.0.1:18000/ready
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
invalide ou un dernier message trop volumineux, `503` pour une indisponibilité de Bedrock, `504` pour un délai
dépassé ou `500` pour une autre erreur.

Pour l’intégration web, utiliser `fetch` avec un corps JSON et lire
`response.body` si la réponse est en SSE. Un bloc lu sur le réseau peut
contenir plusieurs événements ou une fraction d’événement. Décoder en UTF-8
progressivement et accumuler jusqu’à la ligne vide avant de parser le JSON.
Considérer une fermeture sans `done` ni `error` comme une interruption.
Un `AbortController` permet d’annuler une requête depuis le navigateur.

## Délai, readiness et métriques

`LLM_TIMEOUT_SECONDS` limite la génération JSON et les lectures du SDK.
Le flux SSE conserve sa limite totale `LLM_STREAM_MAX_SECONDS`. Le parcours
avec outils met chaque tour en tampon jusqu’à ce qu’il sache si ce tour
déclenche un outil. La déconnexion ferme le flux Bedrock côté client.
Si les en-têtes ne sont pas encore arrivés, le délai réseau borne la
lecture en cours. Aucun retry automatique de génération n’est activé.

`GET /health` vérifie FastAPI. `GET /ready` contrôle les métadonnées Bedrock sans
génération. Il renvoie `503` si le modèle ou le profil est introuvable, inactif
ou inaccessible. Une lecture réussie des métadonnées ne valide pas les droits
d’invocation ni les dépendances RAG. Utiliser une question synthétique pour un
smoke test de génération.

Les logs structurés conservent le délai au premier texte, le code d’erreur et
les compteurs d’entrée et de sortie de Bedrock si disponibles. Les compteurs
sont cumulés sur les tours d’outils. `tokens_per_second` reste vide pour Bedrock,
car la durée d’inférence reçue ne mesure pas uniquement le décodage. Le traçage
LangSmith garde son activation explicite. Pour éviter la journalisation de
contenus, conserver les logs LangChain AWS en INFO ou au-dessus.

## Budget de contexte

| Variable | Défaut | Rôle |
| --- | ---: | --- |
| `LLM_CONTEXT_WINDOW` | 8192 | Plafond applicatif de l’ensemble du tour |
| `LLM_MAX_OUTPUT_TOKENS` | 1024 | Réserve locale et limite de sortie Bedrock |
| `LLM_CONTEXT_SAFETY_TOKENS` | 256 | Marge entre l’estimation locale et le compteur Bedrock |

Le budget initial estimé du prompt est de **6 912 tokens**, avant la réserve des
schémas et instructions d’outils. Le chat conserve le dernier tour entier et
ajoute les tours antérieurs complets qui tiennent dans ce budget. L’estimateur
utilise le tokenizer Qwen existant avec une représentation des rôles et
messages. C’est une approximation indépendante du compteur Bedrock et de la
fenêtre native de Nova. `prompt_token_delta` permet de suivre l’écart. Le
service prend aussi en compte le compte Bedrock constaté avant le tour d’outils
suivant. Si le dernier message dépasse le budget local, l’API conserve la
réponse HTTP 422.

Pour précharger le tokenizer dans le cache de la machine, depuis `ai-service` :

```sh
.venv/bin/python -c 'from app.core.config import settings; from app.services.context_service import ContextService; ContextService(settings).tokenizer'
```

`HF_HUB_OFFLINE=1` permet ensuite d’utiliser ce cache. Le tokenizer, le modèle
d’embedding, les dimensions, le reranking et les index RAG restent en place.

### Mesures historiques avec le chat Ollama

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

Converse transmet les schémas d’outils et les blocs `toolUse` et
`toolResult` séparément. LangChain regroupe les résultats d’un même tour
et conserve les identifiants. Le budget réserve de la place pour les
schémas, les instructions et les résultats avant un appel suivant.

En SSE, un tour avec outils reste en tampon jusqu’à validation. Les explications sans outil peuvent être diffusées progressivement. Seuls les fragments de la réponse finale, ou le résultat
calculé, sont émis selon le contrat `delta` / `done` / `error` existant.
Le délai au premier fragment augmente, y compris pour les réponses sans
outil. La boucle reste soumise au délai de premier texte et au plafond
SSE. Les outils et inférences héritent du contexte de trace LangSmith
local lorsque celui-ci est configuré. Les journaux d’exécution contiennent
les noms autorisés, statuts, durées et compteurs agrégés, sans paramètres
ni montants.

## Optional financial tools

The three financial tools call the private Spring API described in the
[backend README](../backend/README.md#internal-sapio-ai-financial-reads).
Set `FINANCIAL_API_BASE_URL` to Spring's private base URL and provide the
same `SAPIO_FINANCIAL_SERVICE_KEY` to both services via their environments.
Spring must opt in with `SAPIO_FINANCIAL_TOOLS_ENABLED=true`. Keep both
services and their internal headers private. Use fixtures until the data
license and deployment controls have been approved.

A Spring-issued grant enables financial tools for the current generation.
Standalone chat and evaluations can still run without a grant. Both FastAPI
routes share the tool loop and the lifespan-managed HTTP client. Financial
reads have a 15-second deadline by default, four pooled connections, and a
16 KiB response limit. The enclosing generation deadline also cancels the
Python request. Spring and FMP may still complete an admitted upstream call.

The existing three rounds, five tool calls, 8,192 context tokens and 1,024
output tokens still apply. The schema and tool instructions are reserved before
history selection. Each call and tool result is counted before another
inference round. The existing tool loop buffers output until it can render
verified facts and calculator results, so extra inference rounds can
increase time to first text on the SSE endpoint. JSON and SSE event shapes
are unchanged.

Financial results carry structured source, retrieval time, listing, currency,
period and value through the current tool execution. An ambiguous search
asks the user to select a listing. Financial percentage change requires two
retrieved observations with equal listing, metric, currency, unit, scale and
period type, a known fiscal year and dates in chronological order. The
calculator still requires a positive base and its existing input bounds.
Historical financial values are labeled as provider-reported and the separate
percentage change is calculated locally. Financial evidence is scoped to one generation. Spring persists validated citation metadata with the assistant message.

## Trusted Sources Registry

`app/data/trusted_sources.json` is the versioned source policy. FastAPI loads and validates it on startup. `TrustedSources` supports lookup by ID, category and jurisdiction, URL classification, usage constraints, operational availability and evidence requirements. Registry lookup uses local data and does not consult the model or the network.

Add a source by verifying its official website, entering every permitted hostname explicitly and recording the verification date, jurisdiction, category-specific authority, retrieval method, limitations and applicable usage constraints. Source priority depends on the category. For US GDP, BEA precedes FRED and FRED series need originating-publisher attribution. For company statements, official filings take evidential precedence while FMP may be retrieved first through the existing Spring integration. A registered source can be suggested as a resource. It counts as consulted only after retrieval and use for a specific claim.

Investor Relations domains require an individually reviewed exact host and verified issuer ID. The initial issuer allowlist is empty. Sapios Learn availability requires a published version with explicit editorial approval. Content Studio remains responsible for course-level source records and publication decisions. The generic registry API only evaluates the supplied publication metadata and does not ingest courses.

Successful Spring financial reads keep the provider name and attach a registered `sourceId` for FMP. Facts inherit that provenance and receive a deterministic `evidenceId` for the retrieved observation. They retain the listing, metric, period, currency, unit and value. `retrievedAt` describes retrieval and is distinct from reporting dates and fiscal periods. An absent or invalid timestamp and an unknown original publisher are represented as null. No SEC filing link is inferred from FMP data. These metadata are internal groundwork for a future citation contract.

Host classification requires HTTPS and an exact listed ASCII hostname, including explicit subdomains. It rejects credentials, explicit ports, unknown IDNs and lookalikes. Future fetchers must separately control DNS resolution and destination IPs, block private and link-local networks, revalidate every redirect hop, restrict paths where appropriate and treat fetched content as untrusted. A domain match identifies a source and conveys no authorization to retrieve or redistribute. Verify FMP, Reuters and other applicable terms for the actual product use before enabling retrieval or display. See [FMP terms](https://site.financialmodelingprep.com/terms-of-service) and [Reuters licensing](https://www.reutersconnect.com/about-us).

## Parallel web tools (local development)

Install `requirements.txt`, keep `PARALLEL_API_KEY` in your local environment, and run from `ai-service/`:

```sh
PARALLEL_WEB_ENABLED=true python -m uvicorn app.main:app --env-file ../.env --port 18000
```

Omit `--env-file ../.env` if the key is already exported or lives in `ai-service/.env`. Try asking for an official Apple 10-K risk factor via `/chat` or `/chat/stream`. Mocked tests run with `python -m pytest -q tests/test_parallel_web.py`. For a live check, use a single public question and inspect the redacted `tool_events` in the generation log.

Bedrock can select tools within the allowed route. Current public questions start with a Fast search whose category and jurisdiction follow the question. Search ranks registry sources by authority, then publication date, and supplies bounded excerpts. Extract accepts one evidence ID from this generation or from a public Parallel URL already cited in the conversation. If the first sources stay thin, one complementary search is allowed within the same two-search budget. Parallel returns excerpts only. The client checks the exact returned URL, preserves original and canonical URLs and distinguishes the SEC accession, publication date, retrieval time and extracted item's parent evidence ID. Retrieved passages are untrusted, transient tool data. Parallel excerpts stay metadata-only in persistence.

The opt-in development limits are two distinct Fast searches, five results per search, one single-URL extract, four concurrent requests per process and zero SDK retries, under existing generation deadlines. `PARALLEL_TIMEOUT_SECONDS` bounds queue wait and each API operation together. Whole evidence items are removed when they exceed the 900-token per-response limit, 1,800-token cumulative cap or remaining prompt budget. The published list price implies at most $0.003 per generation at these limits; telemetry records estimated cost per initiated attempt separately from billed usage. This is not a durable spending cap. [Parallel pricing](https://docs.parallel.ai/getting-started/pricing)

Remote fetches and redirects are performed by Parallel. Sapio AI validates URLs before dispatch and rejects extract results that return a different URL; the response does not attest to intermediate redirects. Keep this integration opt-in for development pending provider redirect guarantees, tests of indirect prompt injection, approval of retention and redistribution terms, and account-level spending controls. Send public research topics only. There is no shared document cache. [Parallel Customer Terms](https://parallel.ai/customer-terms) · [Parallel DPA](https://parallel.ai/legal/dpa)

## Structured citations

Financial observations and web evidence use the same assistant citation contract. For web-backed answers, Bedrock supplies one claim per line with a short label such as `[E1]` from its request-local tool context. The service validates the references, groups sources by canonical document URL, and replaces raw IDs with numbered links. Invalid references and unsupported formatting produce an abstention. Validation establishes provenance and visibility, not semantic entailment. Financial statements and calculations attach sources deterministically. FMP observations have provider and period metadata without a fabricated filing URL. Rows expose the calculation method when used as operands.

Both chat endpoints return optional `citations`. SSE carries the complete array in `done`; deltas contain only display-safe markers. Tool-backed answers are buffered before validation, so first text arrives after synthesis. The Spring web API stores metadata alongside the assistant message with Flyway V16. The normal conversation ownership, retry and deletion lifecycle protects the citations. Retrieved excerpts, raw evidence identifiers and full documents are excluded from persisted metadata. The browser renders numbered preview buttons and an expandable Sources list using safe Markdown.

Run the citation regression tests with `python -m pytest -q tests/test_citations.py tests/test_parallel_web.py tests/test_financial_tools.py`. Use the Parallel local setup above to test a filing citation. For example, from a private development service:

```sh
curl -N http://127.0.0.1:18000/chat/stream \
  -H 'Content-Type: application/json' \
  -d '{"messages":[{"role":"user","content":"Find Apple’s latest SEC 10-K and summarize one disclosed Item 1A risk."}]}'
```

Source metadata remains subject to access, retention and redistribution review. The development workflow does not attest to Parallel’s intermediate redirects or guarantee claim-level factual accuracy. Do not retain excerpts until source terms and storage rights have been confirmed.

### Development validation

With Qwen3 8B, the citation instructions added 105 estimated prompt tokens. In the first live run, both Apple Search and Extract completed and both evidence items fit, but the model output failed citation validation; the API abstained. The first US GDP trial also abstained after a single successful search. A bounded Apple recheck with an explicit one-sentence answer successfully delivered a validated SEC citation through SSE. The data-center risk in that answer was checked against Apple’s Item 1A. At the published list price, the five Parallel attempts across these trials cost an estimated $0.005. This small run did not establish general model adherence. [SEC filing](https://www.sec.gov/Archives/edgar/data/320193/000032019326000026/aapl-20260926.htm) · [Parallel pricing](https://docs.parallel.ai/getting-started/pricing)

## Local document ingestion

`app.ingestion` accepts local byte inputs or a Content Studio lesson from an operator-supplied root. It does not expose an HTTP endpoint. The pipeline checks source eligibility, parses and cleans into located blocks, then produces token-bounded chunks and provenance. The source IDs and URL rules come from the Trusted Sources Registry. FastAPI chat, Spring and PostgreSQL are untouched. Nothing writes to a database or automatically sends text to a model.

- **HTML** uses Beautiful Soup and the standard-library parser. It recognizes native headings and SEC iXBRL Item/Part labels. Visible iXBRL values, footnotes, rows, columns and spans are retained. The parser can recognize early SEC year headers when ordinary HTML cells have no header semantics. Large tables repeat reliable headers when split. Ambiguous layouts and oversized rows remain inspectable as blocks and are omitted from retrieval chunks with a warning.
- **PDF** uses pypdf layout mode and retains the page number. It handles born-digital text, reports encrypted, malformed, empty and possible image-only files, and withholds blocks with numeric column or chart-like layout. This is a conservative heuristic, not validated table reconstruction. Coordinate-based extraction with pdfplumber or a layout pipeline such as Docling is worth evaluating for financial tables before those PDFs become a production source. OCR and worker isolation are outside this milestone.
- **Learn** uses markdown-it and the Content Studio identifiers and references. Ingestion requires published subject, module and lesson manifests, a manifest link matching the lesson, and a separate `approval.json` with `status: "approved"`, the exact lesson `version`, `lesson_sha256` and `sources_sha256`. The current checkout contains a synthetic fixture; the CLI only accepts that fixture with `--allow-fixture`. Its returned provenance keeps `fixture: true`.

Pinned dependencies are Beautiful Soup and Soup Sieve, markdown-it-py and mdurl (MIT), and pypdf (BSD-3-Clause). These software licences do not grant rights to the processed documents. Before production, confirm processing, retention and redistribution rights per source. Parallel and FMP outputs are outside the local external-file allowlist. Verified investor-relations website records still require registry approval for the specific issuer. Input directories must be operator-controlled. The reader rejects traversal, symbolic links and special files. Byte, page, character, block and table limits apply, and the CLI never fetches a source URL. Host validation does not establish that the bytes were actually downloaded from the declared URL. For shared or unattended use, add process-level CPU and memory isolation and an authenticated acquisition record.

### Reproduce locally

From `ai-service/`, after installing `requirements.txt`:

```sh
python -m app.ingestion --root tests/fixtures/document_ingestion \
  --target 512 --overlap 64 lesson demo foundations risk --allow-fixture
```

The default uses the same pinned Qwen tokenizer as context management. Pass `--tokenizer tokenizer.json` to use a tokenizer file stored under the selected root. The library accepts any deterministic token-count function and explicit tokenizer ID. Add `--include-text` **before** `lesson` or `file` only when text may be emitted. Without it, the CLI prints the provenance, chunk metadata and diagnostics. To compare configurations, repeat with `--target 256 --overlap 32` and `--target 1024 --overlap 128`.

To process an authorized local filing or institutional PDF, place the input and an origin JSON under a dedicated root:

```json
{"format":"html","title":"Apple 2026 Form 10-K","publisher":"Apple Inc.","source_id":"sec-edgar","original_url":"https://www.sec.gov/Archives/edgar/data/320193/000032019326000026/aapl-20260926.htm","filing_form":"10-K","fiscal_year":2026}
```

```sh
python -m app.ingestion --root /absolute/local/dev-fixtures \
  file filing.htm origin.json --authorized
```

For a PDF set `format` to `pdf` and use the registered source and exact PDF URL. Non-UTF-8 markup, unrecognized formats and unsafe sources fail with a short error category. The offline pipeline extracts the SEC CIK and accession from the authorized filing URL and refuses conflicting supplied values. It keeps publication, fiscal and retrieval dates separate and leaves unavailable values empty.

Use `--max-bytes`, `--max-pages`, `--max-characters` and `--max-blocks` before the subcommand to tune the input limits. The result includes a `document` record with stable source identity, raw and normalized content hashes, parser/configuration versions and optional Learn or filing metadata. Each chunk has its own stable ID, parent document version, ordinal, hierarchy, optional locator, content type, hash and measured token count. Overlap is measured on the shared body text, separately from repeated headings and table headers. Supply the previous **document record** with `--previous document.json` before the subcommand to distinguish unchanged content, an update, a parser/configuration change or identical content under a different source identity. The caller retains catalogs of versions and must supersede older chunks before future indexing.

### Development measurement

Measured with the pinned Qwen tokenizer, one run per setting. Apple’s SEC HTML contains Item 1A and a segment revenue table with fiscal years, scales and accounting signs. The BEA PDF retained prose from all five pages; five table/chart-like blocks were marked unverified and excluded. The approved synthetic Learn fixture produced one 37-token chunk under each setting. These are extraction measurements and do not assess retrieval relevance.

| Document | Target / overlap | Chunks | Median / max tokens | Total overlap | Time |
|---|---:|---:|---:|---:|---:|
| Apple 10-K | 256 / 32 | 407 | 193 / 256 | 4,985 | 1.29 s |
| Apple 10-K | 512 / 64 | 279 | 200 / 511 | 4,014 | 1.20 s |
| Apple 10-K | 1024 / 128 | 239 | 108 / 1022 | 3,191 | 1.16 s |
| BEA GDP release | 256 / 32 | 9 | 164 / 255 | 32 | 0.20 s |
| BEA GDP release | 512 / 64 | 8 | 200 / 362 | 0 | 0.15 s |
| BEA GDP release | 1024 / 128 | 8 | 200 / 362 | 0 | 0.16 s |

Ready for an embeddings and vector database prototype over approved Learn and reviewed document chunks. Before production, address PDF table reconstruction, source-specific rights, bounded workers, and retrieval evaluation with the chosen tokenizer. Apply the existing citation and evidence rules when wiring retrieved chunks into generation.

## Local embeddings

Local development keeps Ollama: install the model with `ollama pull qwen3-embedding:0.6b`. The public demo uses `EMBEDDING_PROVIDER=deepinfra` and `Qwen/Qwen3-Embedding-0.6B`. Create one `EmbeddingService.from_settings(settings)` per consumer and reuse it. Await `embed_query(text)` for a financial retrieval query, or `embed_documents(chunks)` for ordered batches of ingestion chunks or strings. Results contain the vector and embedding identity, plus the chunk ID when supplied. Only queries receive the Qwen retrieval instruction.

See `.env.example` for the model, dimensions, timeout per batch, batch size and input limits. Input is byte-bounded locally. Ollama enforces the token limit with truncation disabled. DeepInfra vectors are L2-normalized and stored under a distinct provider identity. Preserve the provider, immutable model revision, dimensions and preprocessing version when creating an index. `EMBEDDING_MODEL_REVISION` is deployment metadata supplied by the operator. Ollama and DeepInfra indexes are not interchangeable; reindex under the new identity without deleting the previous corpus.

## Internal semantic retrieval

Construct `SemanticRetriever(EmbeddingService.from_ollama(settings), storage)` with a
`RagStorageClient.from_settings(settings)` instance. Await
`retrieve(query, owner_id=authenticated_user_id, top_k=5, filters={"source_id": "sec-edgar"})`.
The `Retriever` protocol keeps callers independent of the embedding and search providers.
Omit `owner_id` for the shared public SEC corpus. Signed-in retrieval still includes published Learn lessons. Close the storage client with `aclose()` when finished.

After all indexing batches for a version succeed, call
`storage.activate(document, embedding_identity, owner_id=owner_id, expected_chunk_count=len(chunks))`
with the total from the ingestion result. Use the same immutable embedding revision and
preprocessing version when embedding queries.

Use `HybridRetriever(embedder, storage)` to combine PostgreSQL full-text and
semantic ranks. Both retrievers support exact `company` and `ticker` filters.
Run `python -m experiments.retrieval_eval --mode both --judgments experiments/sec_10k_judgments.json --owner-id <authorized-owner>`
from the AI service against the same indexed SEC corpus to compare both modes.

### Optional local reranking

Local development installs `requirements-local.txt` and keeps the official
Qwen3-Reranker-0.6B checkpoint on disk. The public demo sets
`RERANKER_PROVIDER=deepinfra` and does not load Torch. Construct
`RerankedRetriever(HybridRetriever(embedder, storage), create_reranker(settings))`
for a provider-independent retriever that scores the eligible hybrid candidates
and returns up to five. DeepInfra returns probabilities in `[0, 1]` in document
order. The existing hit scores and provenance are preserved.

The model loads on first use and never downloads weights during retrieval.
See `.env.example` for the device, batch size, timeout and worker limit. A busy
worker, timeout or scoring error returns the original hybrid order and logs the
fallback category. A timed-out worker retains its slot until inference finishes.

For a comparable benchmark, run the evaluation once per mode (`semantic`,
`hybrid`, `reranked`) in a fresh Python process with the same judgments and
owner. The script compares top-five quality and MRR@20 across all modes, and
reports candidate Recall@20 before reranking. MRR@32 is available for semantic
and hybrid runs at depth 32 or higher. Reranking only scores 20 candidates, and
the application returns five. Peak RSS covers the Python evaluation process,
including warmup, independently of PostgreSQL and Ollama.

Set `SAPIO_DOCUMENT_SEARCH_ENABLED=true` on Spring and FastAPI to expose
`search_documents` to authenticated Sapio chat requests. It uses the existing
RAG storage settings and a short-lived, request-bound grant for the caller's
document scope. `SAPIO_DOCUMENT_RERANKING_ENABLED=true` on FastAPI optionally
enables local reranking for this tool. Tool evidence is bounded by the chat
context budget.

### DeepInfra sur Lucille

Le service utilise Bedrock par défaut. Pour sélectionner
`deepseek-ai/DeepSeek-V4.1-Flash-1214`, configurez **une pile de démo isolée**
avec `LLM_PROVIDER=deepinfra`, `SAPIO_PUBLIC_DEMO=true` et
`DEEPINFRA_API_KEY` injectée depuis le gestionnaire de secrets.
`SAPIO_CHAT_SERVICE_KEY` doit correspondre à la clé Spring. Les
traces LangSmith doivent rester désactivées. Le modèle et l’hôte DeepInfra
sont épinglés dans le code. `DEEPINFRA_REASONING_EFFORT` est à `none`
par défaut. La boucle demande `low` sur les tours documentaires après
collecte. Les délais et limites habituels restent configurables.

Le mode démo doit avoir sa propre base, ses comptes, ses clés interservices
et, si utilisé, son propre schéma de checkpoints Deep Research. Déployez
Spring et FastAPI ensemble. Le chat et Deep Research utilisent les routes
RAG publiques dans ce mode. Spring y consomme le droit de lecture sans
utiliser l'identité du propriétaire dans la requête SQL. Seul le corpus SEC
public partagé est éligible. Les leçons Learn restent disponibles sur la
plateforme principale et hors du RAG de démo. L’indexeur SEC privé d’un
propriétaire reste exclu du RAG de démo.
Les comptes privés, documents propriétaires et conversations de la
plateforme principale ne doivent pas être importés dans cette pile.

Conservez les quotas et rate limits Spring et provisionnez une clé DeepInfra
dédiée à la démo, avec un budget fournisseur vérifié. Affectez un quota
documentaire et web explicite aux comptes de démo. Le quota documentaire
gratuit par défaut est nul. Les limites par compte ne constituent pas
un plafond global de dépense. Activez Parallel, SEC, FMP et le stockage
RAG avec leurs réglages habituels uniquement si leurs droits de
réutilisation couvrent la démo. Alimentez l’index public avec les derniers
dépôts SEC autorisés et une empreinte d’embedding identique à celle du service.

`GET /ready` vérifie la présence du modèle au catalogue sans inférence
facturée. Cela ne confirme pas le droit d’inférence. Les compteurs du
flux DeepInfra alimentent le journal structuré en tokens et, si fourni,
coût estimé par le fournisseur. Les générations interrompues peuvent
ne pas livrer de métriques. Utilisez la facturation du fournisseur comme
source définitive. Les événements frontend restent les étapes et appels
d’outils enregistrés dans Sapio.

Avant publication, validez les usages, exceptions de rétention, sous-traitants,
lieux de traitement et conditions applicables pour la démo avec les comptes
fournisseurs. [DeepInfra API](https://deepinfra.com/deepseek-ai/DeepSeek-V4.1-Flash-1214/api) ·
[Conditions](https://deepinfra.com/terms) · [Confidentialité](https://deepinfra.com/privacy)
