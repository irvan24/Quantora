# Sapio AI — bilan et reprise du 24 décembre 2026

**Dépôt Quantora, branche `experiment/lucille-prelude-ictus`, base `0a87043`.** Modifications locales non commitées. Ce fichier complète le HANDOFF historique et remplace ses indications de lancement du chat. La validation couvre le chemin déterministe réel et les intégrations simulées décrites ci-dessous. La mise en production des fonctions expérimentales reste ouverte.

## DeepSeek — boucle d’outils native

Le chat DeepInfra n’utilise plus `resolve_turn`, `route_evidence` ni les
relances lexicales pour choisir les outils. Après le contrôle de périmètre,
d’autorisation et de budget, DeepSeek reçoit les outils autorisés, peut
répondre sans appel, ou combiner FMP, SEC, RAG, Parallel et Learn. Les
familles d’outils indépendantes s’exécutent en parallèle. Un index vide
n’empêche pas une autre source publique autorisée. Les citations acceptent
un libellé dans la phrase ; le serveur vérifie toujours les références et
les chiffres. Un échec nomme la cause (`unsupported_number`,
`unknown_reference`, `output_budget`, etc.). Le chemin Bedrock conserve
l’ancienne orchestration.

Budgets DeepInfra : fenêtre 32768, sortie 2048, 5 tours, 8 appels. Les logs
distinguent outils proposés, sélectionnés et exécutés, passages récupérés,
transmis et cités, tokens, coût et `finish_reason`. Aucun raisonnement brut
n’est journalisé.

**Validation locale.** Contrôles hors ligne ciblés, sans appel fournisseur.
La validation en jeu réel est laissée à l’utilisateur.

## Citations et lectures financières — 24 décembre 2026

La génération `56e6a9e6-d5f5-4aef-a4bc-4fa6c8264872` a transmis 12 passages
Item 1A du 10-K MSFT, puis a échoué avec `unsupported_format`. Le brouillon
et la synthèse DeepSeek n’ont été ni journalisés ni stockés. La trace montre
un brouillon sans `[E#]` (`no_references`) puis une synthèse avec 22 libellés
reconnus, tous rejetés. Les formes réparables `[E1, E2]`, `[e1]`, `(E1)` et
un titre contenant une année suffisaient à produire ce rejet. Le validateur
normalise désormais ces libellés vers `[E#]` et le serveur les associe aux
identifiants réels. Les références inconnues, les affirmations non sourcées
et les chiffres financiers restent contrôlés. Une citation n’est plus
rattachée parce qu’un nombre identique apparaît dans un extrait.

L’échec affichait des identifiants bruts `[[cite:sec-edgar:...]]` parce que
le chemin d’échec n’appelait pas `publish_citations`. Ces sources passent
maintenant par les marqueurs `#sapio-cite-n`.

Les cinq lectures `inspect_filing` portaient toutes sur le même 10-K Item 1A.
Elles étaient pertinentes pour la question, mais le packing n’exposait que
4 passages par appel, ce qui a poussé des relectures. `get_company_profile`
et ces lectures ont consommé le droit séquentiel plafonné à 5, puis
`get_financial_statements` a reçu `not_authorized`. Le packing expose
jusqu’à 5 passages, et le droit accepte les séquences 1–8, alignées sur le
budget de 8 appels DeepInfra.

## Diagnostic local des citations — 24 décembre 2026

La génération `570ff01d-0e22-4917-af67-d986981bf689` a encore échoué avec
`unsupported_format` après 15 passages Item 1A. Le brouillon et la synthèse
DeepSeek n’étaient toujours pas conservés. Le premier `inspect_filing` était
en mode `list`, puis trois lectures ont relu la même section avec des
libellés de section différents. Les deux étapes de rédaction ont été
rejetées par le même validateur.

Un mode diagnostic local, `SAPIO_RUNTIME=local` et
`SAPIO_CITATION_DIAGNOSTIC=true`, capture la réponse brute, la version
normalisée, les rejets et la réponse publiée. Il reste interdit si le
runtime n’est pas explicitement local. En observation, seules les erreurs
de format réparables cessent de bloquer. Les références inconnues, les
URL, le HTML, les marqueurs internes, les chiffres non cités ou non
supportés, et les affirmations d’absence documentaire restent bloquants.
Le validateur de production a ensuite été simplifié : le Markdown, les
dates et les références documentaires ne sont plus traités comme des
chiffres financiers. Une affirmation chiffrée non vérifiée est retirée
sans supprimer le reste de l’analyse. Le mode diagnostic local a été
désactivé après la reproduction hors ligne du brouillon Microsoft.

Les relances Microsoft suivantes ont bien produit une analyse citée
côté FastAPI (`cited_passages` 23 puis 20), puis Spring a renvoyé
`INVALID_UPSTREAM_RESPONSE`. Le contrat de citation n’accepte que 15
passages par source. La publication plafonne désormais les passages et
les observations à 15, et borne la section d’évidence à 220 caractères.
Les marqueurs `[n](#sapio-cite-n)` restent publiés pour toutes les
références citées.

Les tests réels suivants ont montré quatre échecs. « Actualités de
Nvidia » était rejeté par `domain.scope` avant DeepSeek. La comparaison
Apple/Microsoft était interceptée par `WorkspaceTools` faute de séries
SEC préchargées. Les relances Microsoft perdaient `inspect_filing` parce
que « vie privée » dans la réponse précédente déclenchait `PRIVATE`.
Les quotas FREE (web 5, documents 0) retiraient Parallel et le RAG.
DeepSeek reçoit de nouveau les outils autorisés ; Spring ne court-circuite
plus une comparaison financière sans données. En local, les plafonds
FREE web et documents de la démo sont relevés, avec la concurrence
inchangée.

## Lucille — synthèse du chat après recherche

La trace locale `8ce6635e-0630-41f3-8dab-554a0ad50e6f` montre cinq preuves
présentées au modèle, un arrêt `stop`, zéro token de raisonnement et six
citations rejetées avec `unsupported_format`. Une extraction répétée a
rencontré le plafond web. Le brouillon brut ne figure pas dans les logs.

DeepSeek choisit et reformule ses appels dans les outils autorisés. Les outils
web épuisés sont retirés des tours suivants. Les relances documentaires
automatiques restent réservées au chemin historique ou aux cas sans preuve.
Dès que les appels sont épuisés, ou si le brouillon échoue à la validation,
le chat peut effectuer une passe de synthèse sans outils avec les preuves
pertinentes et le budget de contexte existant. Les citations enchaînées sur
une même ligne sont validées par segment, avec contrôle des références et des
chiffres. Si aucune synthèse ne passe, le chat indique la limite et pointe
vers les sources consultées. Les preuves conservent leurs règles de
persistance et d’accès dans Sources & Evidence.

L’actualité interroge le registre de sources autorisées au-delà de la
catégorie presse, notamment les publications réglementaires et officielles.
Le classement combine pertinence fournisseur, date, préférence du registre
et diversité des éditeurs. Les sources de presse sous licence et les
domaines émetteurs sans identité vérifiée restent soumis à leur politique
actuelle. Les plafonds d’appels, les quotas, l’ordre SEC et l’isolation des
passages privés sont conservés.

**Validation locale.** 116 contrôles ciblés hors ligne, dont SSE DeepInfra
simulé, échec d’extraction suivi d’une synthèse, classement des sources et
contrôle des chiffres. Aucun appel fournisseur. La validation en jeu réel
est laissée à l’utilisateur.

## Migration expérimentale Lucille · DeepInfra

`LLM_PROVIDER=deepinfra` sélectionne DeepSeek V4.1 Flash 1214 dans la boucle
existante. Bedrock reste le réglage par défaut. Le transport asynchrone
réutilise HTTPX, valide la fin du SSE et recompose les appels d’outils natifs
par index. Il n’exécute aucun appel partiel et ignore le raisonnement brut.
Les flux sont fermés en cas d’annulation. Le seul retry concerne une
connexion non établie. Les tokens et coûts éventuels proviennent du flux
fournisseur. Les chemins simples déjà vérifiés continuent à utiliser les
résultats locaux et les chemins documentaires DeepInfra essaient la réponse
de la boucle avant une éventuelle resynthèse.

Le mode démo est exigé pour DeepInfra. Il nécessite des services, comptes,
clés et bases séparés de la plateforme principale. Les lectures RAG passent
par une route Spring qui exige un droit et renvoie seulement les contenus
Learn publics approuvés. Elle permet le chevauchement de la recherche
publique indexée avec une lecture de fournisseur dans le même lot.
Les appels financiers restent ordonnés par le protocole de droit Spring.
Les preuves et citations utilisent les validateurs et le registre existants.
L'indexage SEC privé existant reste privé.

**Vérifications.** 299 tests Python ciblés et 11 tests Spring ont réussi,
dont le calcul par le flux HTTP Sapio, le rejet d’une injection, le
transport SSE avec deux calls entrelacés, l’annulation, le contrôle d’accès
public RAG et les quotas. Les flux fournisseur des nouveaux tests sont
simulés. Aucune clé DeepInfra trouvée dans l’environnement et les fichiers
locaux contrôlés. Aucun appel de génération facturé. Le fournisseur actif
n’a pas été changé sur la pile du compte principal.

**Validation réelle à reprendre.** Sur une pile isolée avec corpus Learn
public et identifiants fournisseurs, mesurer une question pédagogique,
puis une analyse SEC/FMP/Parallel, une comparaison et une relance RAG avec
rechargement de Sources & Evidence. Enregistrer appels effectifs, TTFT,
latence totale, passages pertinents, fidélité des citations et coûts fournis.
Réutiliser les traces Nova existantes lorsque les questions et sources
correspondent. Pour un premier lot, limiter à 12 inférences de 8 192
tokens d’entrée maximum par inférence, 1 024 tokens de sortie et trois
appels Parallel. Aux tarifs standard affichés pour le modèle
(0,20 USD/M en entrée et 0,60 USD/M en sortie), l’inférence de ce lot
représente environ 0,03 USD hors autres fournisseurs. Confirmer les tarifs
et le corpus avant le lot, garder un plafond agrégé séparé pour le
déploiement public. [Fiche DeepInfra](https://deepinfra.com/deepseek-ai/DeepSeek-V4.1-Flash-1214/api)


## Correctifs pré-bêta (23 décembre 2026)

Aucun appel Nova, Parallel, FMP ou Resend. FastAPI local n’a pas été relancé.

- Les lectures financières internes restent derrière la clé de service et le grant. Une recherche RAG sans grant refuse un `owner_id` privé.
- `/chat` et `/chat/stream` exigent `X-Sapio-Service-Key`. Le loopback n’est plus une authentification, sauf sous pytest si la clé est absente.
- Spring refuse de démarrer sans `SAPIO_CHAT_SERVICE_KEY` et envoie toujours l’en-tête.
- Le P/E transmis à Sapio AI nomme `ratioPeriod`, en général TTM. Un P/E sans période n’est pas présenté.
- Deep Research reste derrière son flag et sa clé. Si le flag est ouvert, les checkpoints `sapio_checkpoints` ne sont pas encore purgés à la suppression de compte.

Voir `AUDIT_PRE_BETA.md` section 10.

## Recherche web Parallel — capacité de premier rang (22 décembre 2026, 22:50 CET)

Aucun appel Nova ni Parallel live. Parallel reste derrière `PARALLEL_WEB_ENABLED` (défaut `false`) et une clé. Le budget inchangé : 2 recherches Fast, 5 résultats, 1 extraction, 4 requêtes concurrentes, 0 retry SDK, timeout 12 s, environ 0,003 USD par génération. Pas de nouveau fournisseur.

### Comportement
- Les questions publiques `current` lancent une recherche dont la catégorie et la juridiction suivent l’intention (macro, politique monétaire, réglementation, fiscalité, actualité, publications).
- SEC, FMP et le RAG restent prioritaires sur les routes documentaires. Parallel n’est plus coupé seulement parce que le RAG est disponible. Après une tentative SEC/RAG publique insuffisante, une recherche complémentaire peut partir, dans le même budget d’outils.
- Un lot mixte RAG/filing + web reste rejeté. Après un passage indexé hors `sapios-learn`, le web reste coupé. Une question `indexed` / `indexé` n’ouvre pas Parallel. Un `document_id` privé n’ouvre pas Parallel.
- Les hits sont classés par autorité du registre, puis par date de publication décroissante ; les pièces jointes SEC restent après le document principal.
- Si les extraits de recherche sont trop minces, une extraction de la meilleure URL officielle est planifiée. Si les sources restent insuffisantes et qu’il reste un créneau, une seconde recherche complémentaire est autorisée.
- Une relance peut réextraire une URL Parallel déjà citée. Les extraits Parallel ne sont toujours pas persistés (`snapshotAllowed` false). Reuters reste hors retrieval web.
- Une réponse web dont la validation échoue passe par une synthèse sourcée plutôt que par un collage d’extraits, lorsque le modèle peut encore être appelé.
- Le Chain of Thought affiche déjà les outils réels `web_search` / `web_extract` et l’étape `web`. Aucun changement frontend dans ce lot.

### Vérification
- 24 tests Parallel / plan de recherche, puis 210 tests ciblés (`test_web_research`, `test_parallel_web`, `test_chat`, `test_citations`, `test_evidence_routing`) et 109 tests documents / scope : verts.
- Couverture simulée : classement BEA avant FRED, dates plus récentes d’abord, relance sans snapshot, recherche vide puis recherche complémentaire, arguments invalides sans appel fournisseur.

### Blocages au déploiement bêta
1. **Activation.** Défaut toujours opt-in. Dans le `.env` racine, une clé Parallel est présente, mais `PARALLEL_WEB_ENABLED` n’est pas défini. FastAPI local (port 18000) a été démarré sans `--env-file` et sans rechargement : il n’a ni le flag, ni le code de ce lot.
2. **Contrats et coût.** README : rester opt-in tant que les conditions Parallel, le DPA, les garanties de redirection et un plafond de dépense compte ne sont pas validés. Le plafond applicatif n’est pas un spending cap durable.
3. **Pas de validation live.** Aucune recherche Parallel ni synthèse Nova n’a été rejouée. La qualité réelle des extraits, de la fraîcheur et de la synthèse reste à confirmer sur un budget autorisé.
4. **Droits.** Les extraits Parallel restent métadonnées seulement. Une relance relit l’URL publique ; elle ne réutilise pas un passage stocké.
5. **Processus.** Redémarrer FastAPI avec `PARALLEL_WEB_ENABLED=true` et `--env-file ../.env` seulement après accord explicite sur le flag, les termes et le budget.

## Interface Sapio AI — Chain of Thought, sources, outils, streaming (22 décembre 2026, 18:40 CET)

Aucun appel Nova ni Parallel. L’identité Sapio (Mulish, tokens clair/sombre, composants existants) est conservée. Les motifs shadcn.io (Chain of Thought / Trace, Sources, Inline Citation, Tool, loader) ont été adaptés dans les composants déjà présents. Aucun paquet `@shadcn` ni SDK UI n’a été ajouté. Reasoning, Plan, Task, Terminal, Code Block et Prompt Input n’apportaient pas de valeur distincte ici.

### Contrat d’exécution réel

Le Chain of Thought n’affiche que les opérations réellement effectuées : outils publics `{name, status}` puis, le cas échéant, l’étape `writing`. S’il n’y a pas encore d’outil, il retombe sur les stages d’activité déjà émis (`documents`, `web`, `financial_data`, `calculation`, `learning_resources`, `writing`). Aucun raisonnement interne du modèle n’est montré.

Adaptation SSE minimale, sans changer l’architecture :

- FastAPI émet `event: tool` avec uniquement `{name, status}` (`running` | `ok` | `error`), noms issus de l’allowlist publique.
- Spring relaie ces événements aux clients `?activity=true`, les persiste dans `conversation_messages.tool_events` (Flyway **V29**) et les renvoie dans `done.tools` et `GET .../messages`.
- Les arguments d’outil, extraits, URLs et statuts internes (`no_evidence`, etc.) restent hors du flux public. `missing_metric` / `no_evidence` / `no_passages` / `already_in_context` sont publiés comme `ok`.
- Les clients historiques sans `activity=true` ne reçoivent pas `event: tool`.

### Interface

- `agent-thinking.tsx` : résumé repliable (`Researching` / `Writing the response` / `Researched in N steps`), ouvert pendant la consultation, replié dès la rédaction sauf si l’utilisateur le rouvre. Historique : mêmes étapes persistées.
- `citation-sources.tsx` : liste repliable `N sources · M passages`, chargement des preuves persistées à l’ouverture, extraits cités / utilisés, lien vers l’original.
- Citations inline `[n]` inchangées dans le principe, aperçu au clic.
- Streaming : caret sur le dernier bloc, `Preparing the response…` avant le premier delta, suivi du bas de fil déjà existant.
- Markdown : tableaux dans un conteneur scrollable, chiffres tabulaires alignés à droite, listes, citations, liens et blocs de code via les tokens Sapio.

Platform Awareness, citations, persistance des preuves et historique sont inchangés dans leur contrat.

### Vérification

- Frontend : 25 tests, `eslint` vert. Décodage SSE des outils, rejet d’un événement `tool` avec champ extra, rejet d’un nom hors allowlist.
- Spring : `ConversationStreamingTest` vert, dont persistance et relais des outils, et absence de `event: tool` pour un client legacy. `FastApiClient` continue le flux après `Tool`.
- Flyway V29 appliqué sur le Postgres local `quantora` (port 5433).
- Navigateur authentifié sur `/sapio-ai`, modes clair et sombre : historique, Chain of Thought persisté, puce de citation, panneau sources et passage persisté, tableau Markdown. Un flux SSE local simulé (sans Nova) a montré `Researching`, l’outil en cours, le repli `Writing the response` et le caret.
- Pas de tour Nova live. Un rechargement d’historique réel après une génération facturable reste à faire dès qu’un budget d’inférence est autorisé.

## Correctifs durables contexte / packing / RAG (22 décembre 2026, 18:00 CET)

Aucun appel Nova ni Parallel. FastAPI et Spring n’ont pas été relancés pour un lot live. Les preuves ci-dessous viennent du tokenizer Qwen, des 10-K SEC HD/MCD téléchargés, du corpus RAG owner 21 (JNJ 578 chunks) et de **282 pytest ciblés**. `SecBusinessExtractorTest` est vert.

### Causes restantes du lot 16:02, et correctifs

1. **Budget de packing à 81 tokens.** `LLM_CONTEXT_WINDOW=8192` est un plafond applicatif (`prompt_budget=6912` après 1024 de sortie et 256 de sécurité). La fiche Nova Lite reste 300K / 10K. On n’élargit pas la fenêtre. `SYNTHESIS_RESERVE` passe de 1400 à 256 (la sortie était déjà hors `prompt_budget`). Les routes documentaires sans calcul omettent les schémas de calculateurs et `TOOL_USAGE_PROMPT`. La synthèse documentaire n’envoie plus le catalogue d’outils : question, extraits compactés, `SYSTEM_PROMPT`.
2. **Pack vide puis `context_budget`.** Un passage trop long est raccourci au lieu d’être abandonné. Un pack mince n’arrête plus la boucle avant statements / RAG. Les `tool_events` de filing sont enregistrés avant l’arrêt budget. Après les outils, une couverture manquante peut encore demander statements, puis une relecture de filing, puis le RAG, dans le budget d’appels.
3. **Follow-up sans ticker.** Une suite qui continue le sujet précédent (pronoms, `précédent`, recouvrement de termes de contenu) réhérite l’émetteur / le filing. Pas de règle spéciale sur les mots « sources » ou « passages ». Une question sans lien (`What is duration?`, musées) n’hérite plus seulement parce que des preuves antérieures existent.
4. **RAG : 1 passage sur 5, français faible, 24,4 s.** `CANDIDATE_K=12`, `MAX_LENGTH=1024`, préchargement du reranker hors pytest. Requête bilingue. Les hits de couverture / forward-looking sont écartés avant de garder 5 passages. `PRIVATE` ne traite plus `indexé` isolé comme privé, pour que le 10-K public reste lisible ; une question `indexé` coupe le web. Tout hit RAG hors `sapios-learn` pose `private_evidence` et coupe le web.

Autres corrections de ce lot : le reranker `_predict` avait été cassé par l’insertion du warmup (repli hybride silencieux) ; les termes Java étaient coupés à 16 avant le gloss anglais ; le score `contains` faisait matcher `est` dans `restaurants` ; `trafic` ajoute `guest` ; les extraits ne coupent plus un chiffre, y compris `159 400 000` ; le packing RAG rattache chaque `cite` à son propre chunk après reclassement.

### Mesures de contexte (HD, grant financier, sans calculateur)

| Composant | Tokens |
| --- | --- |
| SYSTEM | 740 |
| TOOL_USAGE / FINANCIAL / filings.PROMPT / document_search.PROMPT / EVIDENCE | 77 / 73 / 258 / 100 / 149 |
| Schémas filings / document_search / financial / calculateurs | 370 / 742 / 751 / 1043 |
| Instructions + schémas réservés, avant → après | 3558 → **2440** |
| Prompt préparé HD | 844 |
| Budget preuves après prompt | **900** (live 16:02 : 81) |
| Synthèse compacte SYSTEM + question | 841 |

Un extrait de filing ~800–1200 caractères tient maintenant dans le budget. Nova n’a pas été rappelé.

### Packing sur documents réels (extracteur Java + pack FastAPI, sans Nova)

10-K : HD `0001628280-26-019436` (`hd-20260201.htm`), MCD `0000063908-26-000035` (`mcd-20251231.htm`).

| Question | Avant (lot 16:02) | Après extract + pack |
| --- | --- | --- |
| HD concurrence et marges | retrieval `available`, **0** passage vers Nova | 5 passages extraits ; **3** packés ; `competit` et `margin` présents |
| MCD trafic et CA | 0 passage, pas de statements | 5 passages extraits dont **guest counts** ; **3** packés ; `guest count` et `revenue` présents. Les statements restent le canal du CA annuel si le filing ne donne que le cadre. |

Ces packs sont des preuves utilisables pour une analyse. Ils ne prouvent pas encore la synthèse Nova.

### RAG, owner 21, JNJ, sans Spring HTTP

Mesure reconstruite sur le même Postgres Docker (`quantora`, port hôte 5433) : embed Ollama, SQL vectoriel / lexical / fusion, reranker local, packing. Owner 24 : **0** chunk.

| Étape | Temps |
| --- | --- |
| Embed FR premier / suivant | 1708 ms / 42 ms |
| Embed EN / bilingue | 39 ms / 41 ms |
| Vectoriel top 12 | 377 ms |
| Lexical | 110 ms |
| Fusion hybride | 103 ms |
| Rerank 12, premier chargement | **14,4 s** (dont ~2–3 s de load) |
| Rerank 12 à chaud FR / EN | 3,8 s / 3,5 s |
| Packing | ~180–190 ms |

Live 16:02 : 24,4 s de search, surtout rerank à froid. À chaud, le rerank CPU reste ~3,5–3,8 s. Hybride FR+gloss : le premier hit parle déjà d’interruptions de supply chain ; Item 8 et le forward-looking restent dans le top 12. Après rerank + filtre boilerplate, **2** passages Item 1A liés à supply sont packés dans 900 tokens (live : 1 chunk). Ce n’est pas une couverture Item 1A entière.

### Tests

282 pytest ciblés (`test_evidence_pack`, `test_filings`, `test_evidence_routing`, `test_rag_reranking`, `test_scope_platform`, `test_chat`, `test_citations`, `test_context_service`, `test_rag_retrieval`, `test_rag_context_hardening`). Locate CAT, follow-up MCD sans ticker, packing non vide, chiffre non coupé.

### Limites restantes

- Pas de rejeu Nova. FastAPI 18000 et Spring 8080 étaient arrêtés ; le Postgres Docker a été relancé via Colima. Le Postgres local du port 5432 n’est pas la base `quantora`.
- MCD : l’extracteur ne détecte toujours pas les titres Item (`sections=0`). Les fenêtres de 1000 caractères peuvent commencer au milieu d’une phrase, sans couper un chiffre.
- HD : le pack peut garder deux extraits de concurrence proches ; la marge packée vient surtout d’un facteur de risque, pas d’un tableau MD&A.
- RAG : packing 900 tokens n’a gardé que 2 des 5 hits utiles ; le rerank CPU à chaud reste lent ; la recherche live HTTP Spring n’a pas été rejouée (clé RAG absente du `.env` racine).
- Les snapshots `prior_evidence` restent fournis dans la requête ; un hit indexé exige encore le grant document, sans relecture `visible_passages` à la réutilisation.
- `year` de filing reste l’année civile de `periodEnd`.

Les analyses HD/MCD/JNJ ont maintenant des preuves déterministes utilisables. Demander l’accord avant tout nouveau lot Nova. Pas de commit.

## Live retest after identifier / retrieval fixes (22 December 2026, 16:02 CET)

Authorized lot: **12 Nova inferences / $1**. Used **7 inferences**, 31 519 input + 439 output tokens, list-price **~$0.0020**. Parallel unused. Remainder **5 inferences**, unused. No code change during the lot. FastAPI PID 12565 started **16:02:40** on sources dated 15:47; Spring PID 12737; `InstrumentSymbols.class` / `SecFilingController.class` compiled 15:46. Latest identifier and filing-cap corrections were loaded: live `$HD` / `$MCD` became `HD` / `MCD`, `inspect_filing` ran `mode=read`, status `available`.

Accounts: NKE/HD/MCD/follow-up `users.id=24` (no RAG corpus). RAG chat `users.id=21` (JNJ 10-K `f9e5e809…`, 578 chunks). Issuers replayed: NKE / HD / MCD. Artifacts: `/tmp/sapio-validation-lot3/`.

A citation or a retrieved document is **not** treated as success.

| # | Question | Intent | Tools used | Passages to Nova | Synthesis | Result |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | Trouve le dernier rapport annuel de `$NKE`. | `locate` | `inspect_filing` list, symbol `NKE` | 1 metadata row, empty snapshot | skipped (locate) | **Pass** as identification only |
| 2 | Analyse FR concurrence / marges `$HD` | `analyze` | `inspect_filing` read, symbol `HD`, `available`, **results 0** | **0** | never | **Fail** |
| 3 | Trafic + CA annuel `$MCD` 10-K | `analyze` | `inspect_filing` read, symbol `MCD`, `available`, **results 0**; **no** statements | **0** | never | **Fail** |
| 4 | 10-K indexé `$JNJ` supply-chain risks | `analyze` | `search_documents` ×2; **no** `inspect_filing` | 1 of 5 retrieved | Nova wrote from that 1 chunk | **Partial** — RAG reachable, coverage weak |
| 5 | Follow-up on MCD sources / guest counts | `semantic_explain` | none | 0 | resolver reply only | **Fail** |

### Exact answers

**1 — NKE (3.60 s, 5078 / 24 tokens, 1 inference)**

```
Document identifié : NKE · 10-K · 2026-05-31 (2026-05-31). [1](#sapio-cite-1)
Le document original est disponible dans Sources & evidence.
```

`$NKE` → `NKE`. Citation `[1]` → `https://www.sec.gov/Archives/edgar/data/320187/000032018726000088/nke-20260531.htm`, accession `0000320187-26-000088`, period **2026-05-31**, filed **2026-07-15**. Persisted 1 cited row. Snapshot empty (`chunkId` is SHA-256 of empty text) because list mode stores no excerpt. Valid identification. Not an analysis.

**2 — HD (4.64 s, 10354 / 158 tokens, 2 inferences)**

```
Je ne dispose pas de preuves vérifiées suffisantes pour répondre.
```

**3 — MCD (4.61 s, 10384 / 109 tokens, 2 inferences)**

```
Je ne dispose pas de preuves vérifiées suffisantes pour répondre.
```

**4 — JNJ indexed RAG (26.12 s, 4629 / 110 tokens, 1 inference; 24.4 s of that is rerank)**

```
Les passages du 10-K indexé de Johnson & Johnson sur les risques de chaîne d'approvisionnement indiquent que l'entreprise dépend de chaînes d'approvisionnement mondiales complexes et de processus de production et de distribution qui sont soumis à des exigences réglementaires croissantes. Ces facteurs peuvent avoir un impact négatif sur l'approvisionnement, l'approvisionnement et le prix des matériaux utilisés dans les produits de l'entreprise. [1](#sapio-cite-1)
```

**5 — MCD follow-up (1.47 s, 1074 / 38 tokens, 1 inference)**

```
Je ne dispose pas de preuves vérifiées suffisantes pour répondre.
```

### Before / after vs the 15:37 lot

| Scenario | 15:37 lot | This lot | What changed |
| --- | --- | --- | --- |
| NKE locate `$NKE` | Pass, symbol path worked, cover snapshot | Pass, `mode=list`, symbol `NKE`, empty list snapshot | Same identification quality |
| HD analyze `$HD` | `invalid_filing_or_query` symbol=`$HD` | symbol `HD`, read `available`, **0 passages packed** | Ticker fix works; analysis still fails later |
| MCD document + revenue | Cover snippet cited; unsupported claim that the 10-K lacks traffic/revenue; no statements | No snippet, no citation, no statements; canned insufficient-evidence | Absence overclaim gone; still no usable analysis |
| RAG indexed JNJ | not in that lot | French cited answer from `sapios-rag`, no SEC read | Homemade RAG can answer from Sapio when SEC is off |
| Follow-up reuse | not in that lot | no tools, no prior evidence | Reuse path never ran |

### Checks

- **Identifiers:** `$NKE`/`$HD`/`$MCD`/`$JNJ` normalized. HD/MCD no longer die on `$`.
- **Tools:** HD/MCD offered filing + statements + RAG + web. Nova selected `inspect_filing` read. Follow-up statements never ran. RAG chat offered `search_documents` and financial tools, **not** `inspect_filing` or web.
- **Retrieval vs packing:** live `inspect_filing` status `available` means Spring returned passages (`no_passages` would be the empty-extract status). Tool payload to Nova was **18 tokens**: `{"sections":[],"status":"available","untrusted_evidence":[]}`. Deterministic extract on the same HD HTML with the French competition/margin query returns **5 body passages**, including Item 1 “Our industry is highly competitive…”. Same MCD HTML returns 5 body passages; guest-count / comparable-sales language exists in the HTML (guest count ×6) but the live chat never received those passages. MCD extract still has `sections=0`.
- **Why Nova saw nothing:** after the first HD round, packing limit = `min(900, 1600, 6912 − base − 1400)`. Reconstructed HD `base_pack≈5431`, **limit 81**. An 800-char filing candidate is **~245 tokens**. Even a cover-line candidate is **~112**. First candidate does not fit, `visible=[]`. Previous lot packed a short cover line (~123–126 evidence tokens) because that payload was smaller. After the 4000-char FastAPI cap, Spring/FastAPI keep ~900–1200-char body passages, which no longer fit this remaining budget.
- **Follow-up injection:** `_needed_evidence_calls` would reread the filing while excerpts are thin. Telemetry shows only one `inspect_filing` event. The filing tool records `tool_events` **after** the `context_budget` check. A second read can retrieve, pack 0 again, then break on `base + 18 + 1400 > 6912` **before** the event is appended. That matches HD/MCD: 2 inferences, 1 recorded tool, `tool_limit=context_budget`. The thin-excerpt branch prefers another filing read over `get_financial_statements`, so MCD revenue was never requested. Loop then ends with empty `exposed_evidence` and the canned sentence. Dedicated synthesis never ran.
- **Coverage:** HD asked competition **and** margins. MCD asked traffic **and** revenue. Neither dimension was answered. RAG asked supply-chain risks; one packed chunk covers one risk-factor bullet, not Item 1A as a whole.
- **Citations:** NKE `[1]` matches persisted URL/form/period; snapshot empty. HD/MCD/follow-up none. RAG `[1]` maps to chunk `c8b9cb91…` whose hydrated text includes “Reliance on global supply chains and production and distribution processes…”. Semantically related to the question, but the answer is a paraphrase of that one bullet, with the repeated wording “l’approvisionnement, l’approvisionnement”.
- **RAG relevance:** 5 retrieved, 1 in context. Retrieved set also includes `FORM 10-K` (9 chars), Item 7 legal/common stock, Item 8 balance sheet, and the forward-looking caution. Deterministic hybrid search for `supply chain risks` on the same owner ranks the supply-chain bullet first and then Item 1A. Live French query + packing kept only the first chunk. Second `search_documents` returned `no_evidence` in 0.29 s and added nothing.
- **RAG independence:** yes, Sapio can answer from homemade RAG **without** `inspect_filing`. In this lot that isolation came from `domain.PRIVATE`, which matches `indexé` in the user question and sets `public_query=false`, which sets `sec_enabled=false`. Owner 21 had a document grant and corpus. Owner 24, same wording, would have no corpus. A public “JNJ 10-K supply chain” question without `indexé` would still enable SEC first. So RAG is usable, but this chat did not prove combined SEC+RAG, and retrieval quality is not yet analysis-grade.
- **Persistence:** NKE 1 cited row. HD/MCD/follow-up **0** rows. RAG 5 rows (1 cited, 4 retrieved); GET hydrates indexed snapshots for the owner.
- **Follow-up reuse:** question has no ticker/10-K, `route_evidence` → `general`, `domain.scope` → `out_of_scope` (`FINANCE` does not match this wording). Semantic resolver `action=explain` yielded the canned sentence. `PRIOR_EVIDENCE` never ran. Even if it had, the first MCD turn stored no evidence.
- **Latency / tokens:** 3.6 / 4.6 / 4.6 / 26.1 / 1.5 s. RAG latency is rerank, not Nova.

### Precise remaining causes (no fix in this lot)

1. **Filing packing budget.** `SYNTHESIS_RESERVE=1400` plus a ~5.2k document prompt leaves too few tokens for one body excerpt. Retrieval can succeed and still send `untrusted_evidence: []`.
2. **Empty pack + context budget.** After a second thin read, `context_budget` stops the loop; recorded tool events can omit that second read; statements never run.
3. **Follow-up routing.** A sources/passages follow-up without a ticker or `10-K` leaves the document route, so prior-evidence reuse is not reached.
4. **RAG packing/ranking.** Five hits, one kept; several kept-out hits are off-topic; live French query is weaker than the English hybrid probe.

Do not treat HD/MCD/follow-up as successful analysis. NKE locate still works. RAG can be invoked from Sapio independently of direct SEC reads, but this answer is a thin paraphrase of one chunk. Ask before another billed lot. No new architectural refonte in this lot.

## Identifier, retrieval, coverage (22 December 2026, evening)

No new Nova lot. Fixes are generic (not issuer-specific). Nova Lite, homemade RAG, existing tools.

### Root causes (from the NKE / HD / MCD lot)

1. **Ticker decorations.** Nova passed `symbol="$HD"`. FastAPI `Query.symbol` required `^[A-Z0-9]…`, so the call became `invalid_filing_or_query` before EDGAR. Company names remain invalid as tickers (use `search_company`).
2. **Body passages dropped in FastAPI.** `filings.retrieve` skipped any passage whose JSON exceeded **2000** characters. Item-length excerpts (~1100 chars) were discarded; the ~34-character cover line survived. That is why analysis saw a single `SECURITIES AND EXCHANGE COMMISSION` snippet while the HTML 10-K was available. RAG was not in the path (SEC `inspect_filing` first).
3. **Empty topic query + weak cover penalty.** Nova omitted `query`/`mode`. Lexical score was 0. Cover did not match `united states securities and exchange`, so it was not penalized. With the 2000-char filter, cover was the only remaining hit.
4. **Orchestration stopped too early.** Combined document+metric questions were tagged `inspect`. After one thin filing read, Nova answered instead of `get_financial_statements`. Presence of a document citation was treated as enough.
5. **Absence overclaim.** A valid `[1]` on the cover line let Nova say the 10-K had no traffic/revenue discussion.

### Corrections

- `listing_symbol()` / `InstrumentSymbols.canonicalize()` strip `$`, `ticker:`, `NASDAQ:` / `NYSE:` / … then uppercase. Used by filing + financial tool schemas, Spring filing `normalize`, platform symbols, RAG ticker filters.
- Filing excerpts truncated to 900 chars; JSON cap **4000**. Cover boilerplate includes `securities and exchange commission`. Empty-query ranking keeps `score >= 0` (drops penalized cover). Topic boost + gloss for competition/margin/traffic/volume (bilingual), not issuer names.
- If Nova omits `query` on an analysis read, the user question is the topic. Locate defaults to `list`.
- Existing tool loop injects at most one follow-up: reread filing if excerpts are cover-only; else statements when a metric is in the question; else indexed search when granted.
- Combined inspect+lookup/business intent is `analyze`. Validator rejects document-wide absence claims (`unsupported_absence`). Synthesis prompt forbids inferring a whole-filing gap from excerpts.

### Retrieval before / after (deterministic, no Nova)

Fixture HTML: cover commission lines + Item 7 comparable restaurant traffic.

| | Before | After |
| --- | --- | --- |
| FastAPI packing of cover + 1100-char Item 7 | Item 7 dropped (`>2000` JSON); cover kept | Both kept; Item 7 present (`test_filings`) |
| `$MCD` / `nasdaq:msft` tool args | validation error | `MCD` / `MSFT` |
| Empty query extract | cover first among score 0 | cover penalized and dropped; traffic body selected (`emptyQueryStillPrefersBodyOverCoverBoilerplate`) |
| French `trafic des restaurants` | no `traffic` term | gloss + Item 7 boost; first passage is MD&A traffic |

Tests: `test_identifiers`, `test_filings`, citations absence, evidence-routing combined intent, `test_prefixed_ticker_and_thin_filing_trigger_statements_follow_up`, `InstrumentSymbolsTest`, `SecBusinessExtractorTest`. 162 pytest targeted; Java identifier + SEC + streaming green.

Ask before another billed Nova lot. Suggested retest: HD-style `$` ticker analysis, combined document+revenue, locate still metadata-only.

## Live analysis quality (22 December 2026, 15:37 CET)

Authorized lot: **8 Nova inferences / $1**. Used **5 inferences**, 25 655 input + 234 output tokens, list-price **~$0.0016**. Parallel unused. Remainder **3 inferences**, unused (no architecture change mid-lot). Account `users.id=22`. FastAPI PID 63217 and Spring PID 63218 restarted on current sources; Flyway **V27** applied `2026-12-22 15:35:52`. `SecFilingController.class` compiled 15:30.

Issuers **NKE / HD / MCD** (not JNJ / PFE / KO). No excerpt-dump heading. Coverage was **not** limited by the 3×800 packing cap: Spring returned **one** cover-line snippet.

| # | Question | Intent | Tools offered | Tools used | Stop | Synthesis | Result |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 1 | Trouve le dernier rapport annuel de `$NKE`. | `locate` | inspect_filing, search_documents, statements, profile, search, web, calculators | `inspect_filing` ×1 `available` | `document_located` / `tool_use` | skipped (locate) | **Pass** for retrieval presentation |
| 2 | Analyse FR concurrence et marges `$HD` | `analyze` | same | `inspect_filing` ×1 `invalid_filing_or_query` symbol=`$HD` | `context_budget` | never | **Fail** — no evidence |
| 3 | Trafic restaurants + CA annuel `$MCD` 10-K | `inspect` (wanted analyze+lookup) | same | `inspect_filing` ×1 `available`; **no** `get_financial_statements` | `end_turn` | 2nd Nova turn on cover snippet only | **Fail** as analysis |

### Exact answers

**1 — NKE (4.16 s, 5025 / 24 tokens)**

```
Document identifié : NKE · 10-K · 2026-05-31 (2026-05-31). [1](#sapio-cite-1)
Le document original est disponible dans Sources & evidence.
```

Citation `[1]` → `https://www.sec.gov/Archives/edgar/data/320187/000032018726000088/nke-20260531.htm`, accession `0000320187-26-000088`, period end **2026-05-31**, filed **2026-07-15**. Persisted 1 cited row; snapshot = `SECURITIES AND EXCHANGE COMMISSION` (cover). Valid URL/period/form. Not an analysis, and not advertised as one.

**2 — HD (2.66 s, 10250 / 136 tokens, 2 rounds)**

```
Je ne dispose pas de preuves vérifiées suffisantes pour répondre.
```

Nova called `inspect_filing` with `symbol="$HD"` (schema `^[A-Z0-9]…`). No passages. No citations. No evidence rows.

**3 — MCD (3.31 s, 10380 / 74 tokens, 2 rounds)**

```
Le dernier rapport 10-K de McDonald's Corp (MCD) est disponible, mais il ne contient pas de section spécifique sur le trafic des restaurants ou le chiffre d'affaires annuel. [1](#sapio-cite-1)
```

Citation `[1]` → `https://www.sec.gov/Archives/edgar/data/63908/000006390826000035/mcd-20251231.htm`, period **2025-12-31**, filed **2026-02-24**. Persisted 1 cited row; **same cover snapshot**. Nova did not `read` a topic query and did not call statements. The claim that the 10-K lacks traffic/revenue is **unsupported** (the packed proof is a heading, not Item 7 / statements). French request, English-shaped answer.

### Checks

- **Tools:** schema included financial + filing + web. Selection: inspect only. `$` ticker and list/cover snippet blocked the rest.
- **Passages:** 1 in-context each for NKE/MCD; cover boilerplate, not topic-ranked body. `sections: 0`. Identical `chunkId` `08d6cb02…` on both cover snippets.
- **Context budget:** NKE 1 round by design. HD `context_budget` after a failed tool. MCD stayed under budget; generation ran.
- **Synthesis:** locate correctly skipped. HD never. MCD’s second turn is a completion **without** documentary body or figures (`citation_stats` valid 1, no `repair`, no `partial_excerpts`).
- **Citations:** NKE/MCD `[1]` match persisted `evidenceId` / URL. HD none.
- **Persistence:** `conversation_message_evidence` **2** rows (NKE, MCD), `role=cited`, `snapshotAllowed=true`. GET `/evidence` returns them. Script looked at `content` instead of `items` at first.
- **Latency / tokens:** 4.2 s / 2.7 s / 3.3 s. Total ~$0.0016.

### Observed blockers (no fix in this lot)

1. Ticker `$HD` not stripped before `inspect_filing`.
2. Filing tool returned a **cover-line** excerpt as the only passage; bilingual/boilerplate ranking did not dominate this live HTML.
3. After that snippet, Nova answered instead of `mode=read` + `get_financial_statements`.
4. `document_intent` mapped the MCD “que dit…” question to `inspect`, not analyze/lookup.

Do not treat these chats as a successful financial analysis. Locate metadata works. Ask before another billed lot.

## Document analysis quality (22 December 2026, late)

Live chats retrieved EDGAR HTML and then showed English « Extraits vérifiés du document récupéré ». That was **not** a rejected Nova analysis replaced by better prose. After packing up to five ~1200-character snippets, the tool loop often stopped on `context_budget` / `execution_budget` with **empty `evidence_summary`**, so the dedicated synthesis turn never ran. When Nova did write uncited prose, `validate_web_text` failed (`no_references` / `unsupported_format`) and the excerpt dump was returned as a finished answer. SEC citations also collapsed several passages onto one URL-level source.

Generic pipeline fixes (no issuer/form hacks):

- `document_intent()` separates locate / inspect / lookup / summarize / analyze / compare / deepen. Locate presents metadata + original link via Sources; it does not dump cover-page English as the answer.
- Filing packing: at most 3 excerpts × 800 characters, 6 aliases, `SYNTHESIS_RESERVE=1400` so Nova has headroom. `context_budget` now actually ends the tool loop.
- Tool-less synthesis uses the user question plus packed excerpts (not the Converse tool transcript, which would require `toolConfig` and often starve generation).
- Citation policy: qualitative framing may omit `[E#]`; figures still need a cited passage. Bounded `repair_citations()` attaches labels from available evidence. Security/provenance checks are unchanged.
- Raw excerpts are labeled **partial**, max two snippets, only if synthesis and repair both fail.
- Each SEC passage has `evidenceId` `sec-edgar:` + sha256, `chunkId` of the text, `documentVersion` of accession|url. Spring accepts that id. Main answer cites `[n]`; full text stays in Sources & evidence.
- EDGAR ranking: accent-fold + bilingual gloss, boilerplate penalty (cover, TOC, forward-looking legends), drop non-positive scores when any passage scores above zero.

Simulated: `test_citations`, `test_evidence_routing` (intents), `test_scope_platform` (uncited JNJ synthesis, KO tool-stop + tool-less synthesis, locate CAT), `SecBusinessExtractorTest.ranksTopicPassagesAboveCoverBoilerplate`. **No new billed Nova lot** — ask before another.

## Documentary evidence persistence (22 December 2026)

Classic chat now associates retrieved / in-context / cited passages with the assistant message. Flyway `V27__add_conversation_message_evidence.sql`. FastAPI emits `done.evidence` (max 24). Spring validates (`EvidenceMetadata`), stores per owner, and deletes with the conversation.

Storage rights: SEC HTML excerpts may be snapshotted (≤1400 chars). Indexed RAG chunks are referenced (`document_id` / `chunk_id` / `document_version`) and hydrated from pgvector on GET for the owning user. Parallel and FMP stay metadata-only. No system prompts, secrets, or model traces.

Follow-ups send at most 8 prior cited/in-context titles. Snapshots re-enter the model only when the new question refers to sources, citations, passages, or `[n]`. History is not dumped wholesale.

UI: interactive `[n]` markers remain; a collapsible **Sources & evidence** block lists document/passage counts and loads original text on demand via `GET /api/conversations/{id}/messages/{messageId}/evidence`. A third-column evidence panel was not added: it would duplicate the citation preview and history drawer on the existing Sapio layout.

No extra Nova/Parallel/FMP calls. Simulated tests: `test_evidence_ledger.py`, `ConversationStreamingTest.persistsDocumentaryEvidenceForTheOwnerAndReusesItOnFollowUp`. Ask before another live lot.

## Document retrieval in classic chat (22 December 2026, evening)

Work is on `feature/learn` still, uncommitted, layered on the earlier local AI changes. Deep Research was not redesigned. FastAPI (`127.0.0.1:18000`) and Spring (`127.0.0.1:8080`) run the latest chat and filing code.

### Live validation (authorized, 22 December 2026)

Three classic-chat turns via Spring, new account `users.id=21`. Parallel was offered and **not** selected. **7 Nova inferences**, 38 082 input + 905 output tokens. List-price estimate **~$0.0025**. No Parallel search/extract. SEC EDGAR HTML downloads are unmetered fair-access.

| Test | Route | Tools offered | Tools used | Document | Passages | Outcome |
| --- | --- | --- | --- | --- | --- | --- |
| Latest 10-K `$JNJ` segments | `document` | inspect_filing, search_documents, statements, profile, search, web, calculators | inspect_filing ×2 | `jnj` 10-K HTML, 5 then 0 passages + 16 section titles | 5 in context | SEC succeeded. Round 3 hit `context_budget`. User saw insufficient evidence. 7.8 s, 16 848 / 222 tokens. |
| French risks `$PFE` annual report | `document` | same | inspect_filing ×1 | `pfe` 10-K HTML, 5 passages | 5 in context | SEC succeeded. Nova wrote 520 tokens **without `[E1]`**. Citation `no_references` abstention. 6.3 s, 10 563 / 544 tokens. |
| `$KO` 10-K volume + annual revenue | `document` | same | inspect_filing + get_financial_statements | `ko` 10-K HTML, 5 passages; statements `available` | 5 in context | Both providers succeeded. Loop stopped on `context_budget` / `tool_use`. User saw insufficient evidence. 5.0 s, 10 671 / 139 tokens. |

Root cause of the empty answers: evidence was retrieved and then **discarded**. `needs_document` after a tool-budget stop yielded the generic refusal. Citation validation also treated uncited prose as a final answer string, so sourced excerpts never ran.

Generic fix (not issuer-specific): keep retrieved excerpts when the loop stops; if the model omits `[E1]`, publish those excerpts with their citations instead of refusing. Simulated tests cover uncited 10-K prose and a follow-up tool round. **Not re-run live** — 1 inference remained, below a full 2–3 round chat. Ask before another Nova lot.

### RAG corpus (storage-authorized)

SEC Webmaster FAQ allows reuse of public EDGAR filings. `SAPIO_SEC_BUSINESS_CONTENT_REUSE` defaults true. Parallel/FMP were not stored. Indexer: `python -m app.ingestion.public_index --authorized` (operator attestation, cache under `/tmp/sapio-sec-filings`, identical Spring batches are no-ops). Chat does **not** index on every `inspect_filing`.

Live DB `127.0.0.1:15539`, owner **21**: **2** documents, **1322** chunks, **1322** embeddings (JNJ 578, PFE 744, 10-K HTML, Qwen3 0.6b / 1024-d). The old 926-passage eval was a disposable database, not this volume.

Hybrid retrieval without Nova: English segment query returned Item 1, Item 7 and Item 8 segment chunks. French risk query returned Item 1A table context plus weaker neighbours. Section prefixes and some `Table context:` headers are kept. Complementary multi-topic hits (R&D + litigation) work. French→English is lexical/hybrid, not a translation model.

### Root causes (not company-specific)

1. **"Latest 10-K" was classified as `current`.** `latest`/`dernier` plus a business word (`revenue`, `risks`, …) short-circuited to Parallel/unavailable **before** filing detection. That is why a request to retrieve the latest annual report never reached EDGAR when web was off.
2. **Filing HTTP timeout was 15 s.** Spring’s SEC client already allows 20 s for the HTML download. FastAPI aborted first. A real 10-K read looked like `provider_unavailable`.
3. **Form strings were literal.** `10K` never matched EDGAR `10-K`.
4. **Document routes stripped financial tools** and treated every RAG hit as private, so SEC + statements + complementary web could not follow a public index miss.
5. **Term search dropped every passage** when the query language did not appear in the English filing. Empty evidence then refused instead of returning section-ranked snippets for a second read.
6. **A 10-K / Item 1A web_extract shortcut** existed. Removed. One generic extract of a single discovered public document remains when nothing was cited yet.

### What now works in classic chat (simulated)

- Public US filings go through `inspect_filing` first (HTML 10-K, 10-Q, 8-K, 20-F, 6-K, DEF 14A, amendments). RAG is complementary when the index is enabled, not a prerequisite.
- “Latest” omits year unless the user named one. Forms are canonicalized. Passages are returned even when query tokens miss; headings stay available for a refined read.
- After an EDGAR attempt, `get_financial_statements` / profile / search stay on the schema. Parallel may run for official publications EDGAR does not host. Indexed `sec-edgar` / `sapios-learn` hits no longer block a later SEC read.
- Filing reads use a 30 s timeout and a 48 KiB body cap. Chunking is unchanged: section prefixes and table headers are still preserved in the existing ingestion path.

### Still limited

- Live chat+RAG after the excerpt fallback was not retested (Nova budget). Combination remains: SEC first, then `search_documents` in a later round; mixed SEC+RAG in one batch is still rejected.
- RAG documents are **private to the indexing owner**. Other accounts will not see this corpus.
- On-demand index is the operator CLI, not an automatic write after every read. Re-index skips unchanged cached bytes.
- HTML 10-K chunking (512/64) keeps headings; large tables still split. French questions retrieve Item 1A labels but also off-topic chunks.
- Non-HTML primaries, PDFs, transcripts, IR sites: Parallel or a later parser. No extra Parallel calls this lot.
- Deep Research unchanged.

Do not push without a separate request. **Further Nova/Parallel/FMP calls need a new budget.** Suggested retest: 3 chats, 8 inferences, $1, owner 21, including one French risk question and one follow-up on an already indexed issuer.

## Activation locale et validation réelle

- FastAPI et Spring ont redémarré avec Parallel, le RAG et le reranking activés. Les clés ont été prises dans la configuration locale ou générées pour le transport interservices, uniquement dans les processus. Le lancement local reprend l’empreinte du modèle Ollama installé. SEC reste le fournisseur financier primaire et la valorisation FMP reste activée. Next.js a également redémarré. Les trois contrôles HTTP répondent 200.
- PostgreSQL répond avec pgvector 0.8.2, mais la base liée au tunnel local ne contient aucun document RAG actif. Aucun contenu de test n’a été ajouté à cette base partagée. Fournir un corpus dont le stockage est autorisé, avec le compte propriétaire prévu pour les documents privés, ou connecter une base existante déjà indexée. Tant que l’index est vide, le chat ne peut produire aucune citation provenant du RAG.
- Le serveur Ollama a produit un vecteur de 1024 dimensions. Qwen3-Reranker a classé le passage pertinent en premier. Parallel a rendu deux résultats acceptés avec l’adaptateur Sapio puis un document extrait. SEC et FMP restent à vérifier par lecture effective sur la pile relancée.
- Nova Lite omet parfois le champ de texte de `resolve_turn` même lorsque l’action est `explain`. Le schéma accepte l’absence du champ et réutilise la génération gardée si l’explication manque. Le comportement est reproduit sur Nova et le second passage est couvert par le test ciblé. Les erreurs sont classées par champ autorisé et type, sans valeurs, texte des conversations ni jetons. Huit inférences, une recherche et une extraction ont été consommées. Aucun appel de validation supplémentaire à Nova dans ce lot.
- Les passages indexés peuvent appartenir à un compte et contenir du texte que le modèle pourrait reprendre dans une requête externe. L’ordre sûr reste la collecte publique initiale, puis les lectures privées et la synthèse. Le blocage après exposition reste actif. Les lectures financières combinées avec la synthèse documentaire n’ont pas été étendues dans ce lot. Les tests ciblés d’intégration simulée et la régression Nova passent.

## Audit ciblé des capacités Nova Lite

État du chat local relevé sur le processus FastAPI et ses paramètres effectifs. Les journaux montrent des appels Bedrock réels issus des essais utilisateur. Sur les sept dernières requêtes relevées, aucun outil métier n’a été exécuté et cinq décisions structurées ont été rejetées. Les journaux ne distinguent pas le motif de rejet et ne démontrent pas qu’un outil n’a jamais été sélectionné. Les validations de cette intervention sont locales ou simulées.

| Intégration | Chat classique, outils et conditions | Deep Research | État constaté et dernière validation |
| --- | --- | --- | --- |
| Nova Lite et contexte | Converse avec historique borné et page validée. `resolve_turn` est une décision isolée, sans accès direct aux services | Plan et synthèse via orchestrateur | Appels utilisateur réels observés. Décisions invalides à diagnostiquer sur une trace structurée minimale. |
| Parallel | `web_search`, `web_extract` sur demandes publiques, avec indicateur et clé. Extraction limitée à un résultat découvert | Opérations de recherche/extraction si activées aussi dans Deep Research | Indicateur désactivé et clé absente de la configuration locale effective. Contrats, extraction et citations testés par simulation. |
| SEC EDGAR | `inspect_filing` via `/internal/ai/financial/filings`. Annuaire local, dépôt HTML, sections, périodes, passages et URL originale. `inspect_business` pour extraits préchargés | Pas de lecture directe `inspect_filing`. Possible via index autorisé, web activé et provenance des états financiers | Connexion Spring disponible et protégée, contrats validés avec fixtures. Lecture EDGAR réelle à confirmer. |
| RAG | `search_documents` via `/internal/ai/rag/search`, droit du propriétaire et filtres de document ou d’émetteur. Passages bornés transmis avec alias de citation. Plusieurs lectures sous budget | Recherche et revérification de visibilité des passages | Désactivé localement, URL de stockage absente. Tests de transport, recherche et citations avec fixtures. |
| Embeddings, hybride, vecteurs | `search_documents` déclenche Qwen via Ollama, puis Spring combine pgvector 1024 dimensions et recherche textuelle PostgreSQL | Même pipeline | Pas de requête à l’index de cette instance. Disponibilité du modèle d’embedding et contenu de l’index à valider sur une configuration autorisée. |
| Reranker | Qwen facultatif entre recherche et emballage du contexte, aucun outil séparé | Même pipeline | Désactivé localement. Classement et comportement sous simulation testés. |
| FMP et lectures Spring | `search_company`, `get_company_profile`, `get_financial_statements` via routes internes financières. Le fournisseur actif des lectures IA est SEC. Le P/E FMP est un chemin local Spring distinct | Recherche d’identité et états avec le fournisseur Spring et droit financier | Contrats simulés. P/E FMP et réponses du fournisseur en direct non vérifiés. |
| Learn | `search_learn`, `read_learn`, `show_learn_resources`. Droits temporaires, catalogue visible et contrôle des identifiants. Les routes financières spécialisées peuvent exclure Learn | Aucun de ces outils | Lecture du texte réel testée via Spring et FastAPI avec Bedrock simulé, refus sans droit observé sur pile active. |
| Données privées, rapports sauvegardés | Lectures dans Spring. Le modèle peut sélectionner la position d’une référence, sans voir le bilan privé. Le document indexé est un cas distinct soumis au droit RAG | RAG autorisé, sans accès général aux données de compte | My Plan et isolation vérifiés en H2. Rapports personnels accessibles via Spring selon propriétaire. |
| Calcul | Pourcentage, variation, croissance composée, CAGR et ROI. `calculate_difference` est réservé au parcours documentaire dédié. Certaines routes exécutent le calcul localement | Variation financière bornée orchestrée | Calculs et validation des opérandes simulés et testés localement. |

Le chat masquait Parallel dès que SEC était disponible et empêchait une nouvelle recherche RAG après SEC. Le raccordement autorise les recherches publiques complémentaires après une tentative SEC et une recherche indexée ultérieure. Après exposition de passages indexés, les appels externes restent bloqués. Les appels indexés et externes dans un même lot sont rejetés. Une route exigeant des preuves documentaires exclut encore les lectures financières ordinaires, à l’exception des opérations documentaires explicitement offertes. La combinaison SEC + RAG + états chiffrés dans un seul tour reste à valider et à compléter. Le chat peut lire un document public hors index via SEC, sans ingestion automatique. Deep Research planifie ses opérations côté application et ne présente pas le catalogue du chat au modèle.

Validation après correction sur 84 tests Python ciblés. Proposition de validation réelle sous autorisation explicite. Jusqu’à trois conversations courtes et huit inférences Nova, deux recherches Parallel et une extraction au maximum. Plafond proposé de 1 USD à confirmer selon les tarifs du compte et les quotas effectifs avant lancement. Valider le RAG local en premier, puis arrêter le lot au premier blocage de configuration. Une preuve HTTP de disponibilité ne remplace pas un test de bout en bout.


## Références conversationnelles et outils de lecture

### Diagnostic et changements

La trace du refus documentaire indiquait `document`, zéro inférence, zéro outil. Sans index ou recherche web disponible, FastAPI renvoyait immédiatement le message d’insuffisance. La recherche Learn ne donnait que des métadonnées. Le classificateur ne recevait pas les références, le catalogue pouvait reprendre la main, et le filtre de sortie pouvait remplacer une explication contenant le mot « leçon ».

Spring reconstruit jusqu’à 12 références à partir des tours complets récents de la même conversation et du même contexte, des citations, de la page autorisée et des titres reconnus. Une page refusée coupe la reprise. Un titre unique est sélectionné directement. Pour les relances, `resolve_turn` reçoit des libellés ordonnés et peut désigner une position revalidée par le serveur. Les titres seuls ne déterminent plus la langue. Les identifiants privés de thèses, rapports et conversations restent dans Spring. Les réponses privées sont exclues de l’historique envoyé au modèle. Aucune migration.

### Inventaire

| Domaine | Outils et services | Ce qui est disponible |
| --- | --- | --- |
| Learn | `search_learn` et `show_learn_resources` améliorés, `read_learn` ajouté | Recherche par catalogue puis texte si nécessaire, sélection de cartes contrôlées, leçon Markdown jusqu’à 12 000 caractères, plan de chapitre ou matière, durée, thèmes, prérequis, objectifs et nombre de questions. Aucun corrigé ni réponse de quiz dans la lecture. |
| Progression | `LearnProgressReader` et `WorkspaceTools` enrichis | Progression du compte, leçons terminées, suite du parcours, trois dernières tentatives de la leçon sélectionnée et objectifs à revoir. Les scores disponibles ne permettent pas d’attribuer une erreur précise. |
| Entreprises | `search_company`, `get_company_profile`, `get_financial_statements`, `inspect_fiscal_years`, `inspect_business`, `WorkspaceFinancials` | Identité, métriques par période, comparaison annuelle, activité et extraits disponibles, P/E conditionnel. Les valeurs dépendent du fournisseur. |
| Dépôts SEC | `inspect_filing` ajouté | Liste ou lecture d’un document primaire par ticker, formulaire, année de fin de période, date de clôture ou accession. Recherche par section ou termes anglais, synthèse sourcée et comparaison via lectures multiples. Le lien original vient des données EDGAR. |
| Recherche | `search_documents` amélioré, `web_search`, `web_extract` conditionnels | Filtrage RAG par identifiant de document réutilisé. Repli SEC pour une recherche publique sans passage exploitable. Recherche des rapports et conversations du compte, reprise du message du rapport et de ses sources dans Spring. |
| Calcul | `calculate_percentage_growth`, `calculate_percentage_change`, `calculate_compound_growth`, `calculate_cagr`, `calculate_roi`, `calculate_difference` | Calculs bornés. Différence documentaire uniquement à partir des extraits justifiant les opérandes. |
| Espace personnel | `WorkspaceTools`, `PlatformGuidance`, lecture locale par référence | Statut, hypothèses enregistrées, invalidation et revues des thèses. Plan, objectifs, prochaine revue, liste de suivi, portefeuille, dates du journal, profil et quota glissant Deep Research. Des extraits sont plafonnés. Ces services n’exposent pas les bilans privés au LLM. |
| Fonctionnalités | `PlatformRegistry`, `PlatformRouter` | Fiches validées, disponibilité, capacités, limites et navigation par carte résolue par Spring. |

### Limites opérationnelles

- L’accès direct à EDGAR utilise les droits financiers temporaires, la clé interservices, le catalogue SEC et le contact configuré. Le serveur fixe les hôtes et reconstitue les chemins. La politique de réutilisation et les CIK réservés aux liens sont respectés. Aucun ajout automatique à l’index. Au plus cinq résultats, deux archives historiques supplémentaires sur période explicite et cinq passages par lecture. Formats HTML primaires uniquement pour le texte. Les pièces jointes, tableaux complexes et PDF ne sont pas couverts par cette extraction.
- La sélection de sections et les comparaisons dépendent de la qualité du balisage, des appels choisis par le modèle et des budgets existants. L’année désigne celle de fin de période, ou du dépôt en son absence. Le modèle reçoit des extraits, pas le rapport entier. Aucune recherche SEC après exposition de passages de l’index privé. Les références et les nombres sont vérifiés avant publication, sans garantie sémantique complète de chaque proposition.
- Pas de source de facturation, de formule d’abonnement, de droits commerciaux par formule, de statistiques générales d’usage ni de consensus analystes identifiée pour le chat. Pas d’outil dédié aux pairs, au calendrier des résultats, aux séries économiques internes, à la totalité des profils sectoriels ni aux relations thèse–rapport. Les risques qualitatifs restent limités aux textes réellement consultés. Les cartes et citations, et non chaque mention libre ou chaque résultat intermédiaire, alimentent la mémoire. L’ordre, le changement de page et la fenêtre d’historique peuvent limiter la reprise.
- Vérification locale sans AWS payant. 225 tests Python réussis puis 37 tests ciblés après les derniers ajustements, dont repli RAG vide → SEC. 23 tests Spring distincts répartis entre plateforme, accès, conversation et extraction. Parcours de six tours Spring → FastAPI sur H2 jetable, deux comptes, contenu réel de deux leçons, relance et My Plan. Bedrock et documents SEC simulés. EDGAR en direct, index de production et qualité de synthèse réelle restent à valider. Les autres sections ci-dessous décrivent les étapes antérieures.

## Compréhension conversationnelle du chat

- Trace réelle avant correction après la salutation Spring. FastAPI recevait 3, 5, 7 puis 9 messages. Deux décisions `out_of_scope`, puis deux `clarify_scope`, toutes avec zéro inférence et zéro outil. Le retour anticipé de `ChatService._tool_response` traitait une absence de correspondance dans `domain.scope` comme une décision définitive.
- Le chat écarte les historiques refusés ou contaminés avant le routage. Les interdictions explicites et le contrôle des conseils restent locaux. Pour une intention non reconnue, Bedrock reçoit les tours complets dans le budget de contexte et un seul schéma de réponse `resolve_turn`, sans outil exécutable ni jeton d’accès. Une explication générale ou une clarification peut être rendue en une inférence. Une demande de vérification revient au circuit normal, avec ses droits, sources et limites. Une sortie invalide reste bloquée. Deep Research conserve son filtre strict.
- Suppression du prérequis lexical pour proposer les outils Learn sur les routes compatibles avec autorisation. Le prompt commun conserve les consignes financières. Les titres et cartes restent soumis aux contrôles de sélection. Aucun dictionnaire de fautes ou réponse propre aux exemples.
- Validation hors ligne avec Bedrock simulé. 204 tests ciblés réussis au premier passage, puis 34 sur le routage et la sécurité et 17 sur le dernier ajustement conversationnel et Learn (sélections recouvrantes). Scénarios français et anglais sur plusieurs tours, changement de sujet, injections, réponse invalide, sélection et rejet de ressources, appels multiples, JSON et SSE. Les simulations vérifient le chemin et les protections, sans mesurer la justesse des décisions réelles de Nova.
- À confirmer sur Bedrock réel dans une nouvelle conversation. Les demandes ambiguës nécessitant des outils ajoutent une inférence. Un sujet externe inconnu peut nécessiter une décision du modèle, tandis que les interdictions explicites restent sans inférence. Les règles locales de Spring et les routes de preuves dédiées restent prioritaires. Une demande mixte avec lecture obligatoire peut nécessiter une relance pour Learn.

## Relances et disponibilité des données

Transfert local vérifié. Au redémarrage, la synchronisation SEC a importé 10 314 cotations, dont AAPL et MSFT sur NASDAQ. Les contrôles HTTP de Spring, FastAPI, Sapio AI et du catalogue Learn ont répondu 200. Le P/E FMP en direct reste à confirmer. Les clés temporaires entre services et les indicateurs de lancement locaux ne sont pas enregistrés dans Git.

- Spring reprend la question et les cartes du dernier tour complet de la même conversation et du même contexte. Une page refusée invalide la reprise. Les bilans de compte restent hors du contexte modèle. Le catalogue peut lister la suite par module ou avancer par groupes de trois. La relance sur une thèse lit son statut effectif et demande la société en cas d’ambiguïté.
- Une entreprise nommée dans le message peut être résolue par l’annuaire et réutilisée dans une demande de P/E. Les dépôts SEC ne fournissent aucun prix. La lecture distincte du P/E fourni par FMP reste locale et désactivée par défaut. Elle exige `SAPIO_LOCAL_VALUATION_ENABLED=true`, les outils financiers actifs, FMP configuré, le même symbole et marché, un ratio positif et une fiche récupérée depuis moins de 24 h. La date affichée est celle de récupération. Ne pas activer en production sans vérifier les droits du fournisseur. Aucun basculement automatique des états SEC vers FMP.
- Lancement local depuis la racine du dépôt en transmettant à Spring les variables du fichier local pour le contact SEC, la synchronisation du catalogue et la clé FMP. Ne jamais copier les secrets dans le dépôt. Vérifier `sec_catalog_snapshot` avant d’interpréter un échec d’identification.
- 11 tests Spring et 6 tests client réussis. Parcours de 7 tours sur H2, catalogue réel et sociétés de test, dont 31 leçons restantes après les 3 premières, statut personnel, aide à l’analyse et reprise AAPL pour Valuation. P/E testé avec une fiche simulée et en cas d’absence de chiffre. Aucune inférence AWS exécutée pendant cette vérification.

## Extension des outils après les essais utilisateur

- Le registre Spring `WorkspaceTools.Domain` sélectionne au maximum quatre domaines par demande. Les réponses privées sont composées uniquement dans Spring, avec le compte authentifié et les services existants. L’historique envoyé au modèle exclut ces tours. Aucune modification du compte, aucun ordre, aucun nouvel accès interservice aux données privées.
- Les lectures couvrent le profil investisseur, les dates du journal, My Plan, la Watchlist, les positions valorisées, les thèses enregistrées et leurs révisions, la progression, les quiz récents, les suggestions selon le temps disponible, les visites, les conversations par titre, les rapports et leurs sources. Les cartes de conversation vérifient le propriétaire à chaque ouverture. Les demandes d’activité du jour regroupent les révisions et Learn. Les textes privés ne font pas l’objet d’une interprétation par le modèle.
- Pour les données publiques, `WorkspaceFinancials` résout jusqu’à deux émetteurs et cinq exercices. Calculs décimaux sur le même exercice avec preuves SEC. Les outils FastAPI `inspect_fiscal_years` et `inspect_business` ne voient que les séries et extraits publics autorisés du tour. Les chiffres et références sont rendus à partir des enregistrements. La comparaison de thèse reste locale, sans verdict automatique de validité.
- Réutilisation des outils existants de recherche de société, profil, états financiers, calculs, Learn, documents et web. Les options de la section de lancement restent nécessaires, en particulier le contact SEC, le fournisseur SEC et les autorisations financières. Les données manquantes ne doivent pas être extrapolées.
- Deep Research utilise sa limite réelle sur 24 heures glissantes si activé. Aucun contrat FREE/PRO, solde de chat, échéance de paiement ou flux de notifications vérifié. Pas de nouveau service de paiement, de consensus analystes, de valorisation historique ni de performance transactionnelle réelle.
- Vérification incrémentale réussie sur 12 tests Spring, 44 FastAPI et 6 client, puis neuf tours SSE sur H2 jetable avec contrôle des cartes et de l’isolation. Comparaison publique avec modèle simulé. Aucun appel AWS facturé. Les résultats réels SEC et Bedrock, les données personnelles non vides et les paraphrases non couvertes restent à valider selon les autorisations.

## Mise à jour après essais dans l’interface

- Le registre bilingue `backend/src/main/resources/platform-registry.json` décrit les écrans, alias, routes, paramètres et limites. Pour ajouter un écran, mettre à jour ce fichier, vérifier le chemin dans Next et les listes autorisées de `PlatformComponent`, `sapio-sse.ts` et `platform-cards.tsx`. Le contrat FastAPI accepte 24 capacités de 180 caractères maximum. Redémarrer FastAPI avant Spring lors de cette mise à jour.
- `PlatformGuidance` traite les demandes produit, les débutants et la recherche explicite de cours avant le modèle. `PlatformLearnCatalog` relit les ressources visibles à chaque requête, vérifie le manifeste bêta, les révisions et les fichiers associés. Les compléments sont exclus du dénominateur de progression. Aucune leçon n’a été publiée. En développement, activer explicitement `LEARN_DRAFT_PREVIEW=true` dans les deux services Spring et Next. En production, utiliser le même instantané publié via `SAPIO_PLATFORM_CONTENT_ROOT`.
- Les lectures locales passent par `LearnProgressReader` et `ThesisService.health` avec le compte authentifié. Le bilan applique les règles de révision existantes, exclut les archives et ne révèle aucun texte privé. Les réponses de compte sont visibles dans l’historique du propriétaire et exclues des tours envoyés au modèle. Aucune nouvelle permission distante.
- Vérification incrémentale sur 21 tests Spring distincts, 48 tests FastAPI et 6 tests client réussis. Six tours SSE sur H2 jetable ont couvert Thesis Health, le bilan du compte, un débutant, des leçons réelles, un cours inexistant et le ratio d’une entreprise. Les cartes ont été résolues par l’API authentifiée. Refus intercomptes et clé interne vérifiés. Progression contrôlée avec données simulées et catalogue réel.
- Les demandes mixtes restent en partie génératives. Le filtre vérifie la sortie avant diffusion pour les demandes de catalogue reconnues. Les tests simulent notamment un titre et un lien inventés. Les formulations inédites restent une limite du routage et du filtre. Aucun appel Bedrock réel ni parcours complet sur le compte de l’utilisateur pendant cette vérification.

## Suivi et décisions

1. Relecture du HANDOFF, des contrats, des politiques de fiabilité et de coûts, des flux Next, Spring et FastAPI, de la persistance et des indicateurs de fonctionnalités. Le chat passait déjà par Bedrock. Ollama reste utile aux embeddings et expériences historiques.
2. Implémentation isolée des corrections d’interface, d’autorisation, de contexte, de domaine et de recherche. Les versions initiales des trois fichiers non suivis `ai-service/{app/tools/init.py,test_extract_parallel.py,test_parallel.py}` sont préservées. Aucun secret, brouillon Learn ou résultat privé n’est ajouté au corpus.
3. Vérifications ciblées et parcours local sur comptes temporaires. Pas de modification cloud, de publication, d’appel payant ni de migration de la base utilisateur. Pas de nouvelle dépendance. Les indicateurs optionnels gardent leurs valeurs par défaut.
4. Transfert par correctif après comparaison du contenu de chaque fichier avec la base Git. La fixture synthétique `tests/fixtures/document_ingestion/courses/demo/foundations/risk/lesson.md` déjà présente est désormais visible pour Git. L’inclure avec le reste lors d’un futur commit. Les nouveaux fichiers apparaissent comme non suivis tant qu’ils ne sont pas ajoutés à l’index.

## Audit et architecture

| Avant | Après et raison |
|---|---|
| Le lien principal vers le chat perdait la page. Plusieurs onglets Research et Business ne correspondaient à aucune référence. | Next transmet des identifiants minimaux et affiche une origine retirable. Le passage entre pages dure 60 secondes et le contexte d’une conversation expire au bout de deux heures. Un nouvel envoi et une reprise interrompue conservent des références distinctes. |
| Le contexte société dépendait de l’activation des outils financiers. Un historique récent pouvait imposer l’ancienne entreprise. | Spring résout une cotation unique et vérifie le propriétaire des brouillons ou thèses sauvegardées. Il utilise l’annuaire SEC local quand les outils sont désactivés. FastAPI privilégie le sujet explicite, puis la page validée pour une référence implicite. Une page refusée invalide la reprise du sujet antérieur. |
| L’historique pouvait associer des messages interrompus ou rejoués, et réutiliser des cartes d’une autre page. | Spring associe les réponses validées à leur soumission, limite les cartes au même contexte et maintient l’idempotence. Les anciens échanges restent des messages. Les capacités et libellés validés sont séparés des résultats d’outils du tour courant. |
| Une demande de programmation formulée comme une explication pouvait atteindre le modèle. Des outils non présentés pouvaient être demandés. | Le contrôle d’intention précède la génération du chat et le plan de recherche. La liste de schémas proposée limite aussi l’exécution. Un refus coupe la génération ou la publication et supprime les suggestions. |
| Le chat privé dépendait principalement de l’isolation réseau. Les services de données nécessitaient déjà des autorisations temporaires. | Clé dédiée Spring → FastAPI hors boucle locale, contrôles de taille des routes internes, vérification des autorisations financières et de l’appartenance des documents par Spring. La clé interservice ne confère aucun droit sur un compte. |
| Les recherches documentaires consommaient du texte pour des identifiants techniques, avec une place réduite pour les extraits. | Identifiants conservés côté serveur, alias courts côté modèle, budget de 1 200 jetons pour une recherche documentaire obligatoire à périmètre unique, plafond total de 1 800 par canal. Les appels web restent à 900 par réponse. |
| La documentation demandait encore Qwen pour le chat et un fichier de test était ignoré. | Guides synchronisés avec Bedrock et exception Git ciblée. Le lancement et les tests n’exigent aucune publication de contenu. |

**Lecture de bout en bout.** Le navigateur envoie `platformContext` à Spring avec le message. `PlatformRegistry` valide les sections, ressources, libellés de ratio, propriétaire et cotation. `PlatformRouter` traite les navigations simples et la création d’une thèse. Les autres questions passent au chat privé avec une référence minimale et, selon les permissions, des autorisations de lecture par tentative. FastAPI choisit entre réponse locale, clarification, lecture, calcul et génération. Spring persiste le résultat complet et les références validées. Next signale une référence indisponible et préserve le mécanisme de récupération SSE.

Une thèse possédée fournit un contexte d’éditeur. Les données privées restent traitées localement dans Spring sur demande. Un ratio sélectionné fournit un nom. Une valeur ou un prix non vérifié doit rester indisponible. Les contenus Learn en brouillon restent soumis au mode de prévisualisation. Aucun accès aux séries OECD n’a été ouvert.

## Domaine, outils et garde-fous

- `app/services/domain.py` normalise les entrées, écarte les changements de consigne et tâches incompatibles détectés, cherche des indices financiers ou produit et ne reprend un sujet antérieur que pour des relances délimitées. Une demande mixte explicitement interdite est refusée en entier. Réponses locales en français et anglais, avec des formulations espagnoles, allemandes, italiennes et portugaises reconnues. L’exécution de la politique n’ajoute aucun appel modèle.
- Le contrôle est heuristique. Une formulation inédite ou un mot financier utilisé comme prétexte peut passer. Une demande légitime sans vocabulaire reconnu, ou une citation contenant une injection destinée à être analysée, peut être refusée. Le filtre de sortie intercepte notamment les blocs de code détectés, les marqueurs internes et certaines recommandations. Un flux déjà commencé peut se terminer en erreur. Il n’existe aucune garantie de filtrage sémantique exhaustif.
- Les deux modes de chat partagent la préparation de la requête. Le flux sert les explications simples progressivement et garde les brouillons d’outils en mémoire jusqu’à validation. Les événements d’activité et les métadonnées n’exposent pas de raisonnement interne. Le journal de génération consigne la route, le refus, les appels et les jetons sans le contenu du message.
- Réutilisation des trois lectures Spring, des calculateurs Decimal, des outils Learn, de la recherche documentaire et de Parallel. Une vue d’ensemble peut lire le chiffre d’affaires et le résultat net sur deux exercices. Une comparaison explicite de deux ou trois tickers sur un indicateur et un exercice utilise une lecture par société. Les requêtes directes évitent le modèle et la tokenisation. Les faits sont contrôlés par émetteur, place, exercice, métrique, unité et provenance. Des valeurs non comparables ne doivent pas être interprétées comme un classement.
- Les recherches Learn et les cartes restent limitées aux ressources du catalogue autorisé. L’accès web est désactivé sur les contextes privés reconnus et après réception de passages documentaires. Parallel reste désactivé par défaut. Les heuristiques de confidentialité ne remplacent pas une politique de sortie réseau.
- Deep Research conserve LangGraph, les limites de budget et les reprises par exécution. Le plan refuse les tâches hors domaine avant inférence. Chaque recherche demande une question autonome. Aucun agent supplémentaire, classifieur distant ou nouveau magasin vectoriel. Ils auraient ajouté des coûts et des modes de panne sans corriger la perte de contexte.
- Le RAG conserve ingestion versionnée, extraction, découpage, empreintes, embeddings locaux et recherche hybride pgvector. Les passages avec consignes suspectes reconnues sont écartés. Le registre contrôle les liens. Les nombres des affirmations documentaires sont comparés aux extraits effectivement fournis ou aux résultats de calcul admissibles. Une présence numérique ne prouve ni l’unité, ni le sens, ni l’attribution correcte. Le reranking reste facultatif.

## Preuves conservées

| Vérification | Résultat et périmètre |
|---|---|
| Python | Premier contrôle sur clone vierge, 319 réussites et une fixture Markdown manquante. Après correction, 222 tests ciblés réussis sur le domaine, la plateforme, le chat, les données, le web et le routage. 38 contrôles RAG ciblés réussis dans le chantier documentaire. Groupes susceptibles de se recouper, ne pas les additionner. Pas de relance générale après les dernières corrections. |
| Domaine | Dans `tests/test_scope_platform.py`, 13 scénarios légitimes admis et 16 refus attendus en JSON et SSE avant inférence ou outil. Tests distincts sur les relances, les injections, la sortie de code, Deep Research et les autorisations. Échantillon de régression conçu pour ces règles, pas une mesure de généralisation du modèle. |
| Spring | 242 tests sans erreur ni échec dans les derniers rapports Surefire de 44 classes, consolidés après reprises ciblées. Parmi eux, 23 tests de streaming, 10 de routage plateforme et 11 Flyway. La première exécution globale avait échoué sur Docker. Reprise PostgreSQL et économie isolée, 13 réussites. |
| Next | 24 tests réussis, contrôle TypeScript et lint ciblé sans diagnostic. Le processus Turbopack est resté bloqué. `npm run build -- --webpack` a compilé et généré 25/25 pages. Pas de recette visuelle authentifiée du build final. |
| Intégration réelle | Spring → FastAPI en boucle locale, H2 jetable, annuaire AAPL et MSFT de test. Sept tours SSE réussis dans une conversation, Apple puis Microsoft, refus d’async, société absente, guide de thèse, P/E sans valeur et variation de 100 à 125. Rejeu sans doublon, 14 messages, autre compte en 404, FastAPI sans clé en 403. Parcours sans modèle ni fournisseur financier. |
| RAG | PostgreSQL et pgvector isolés, embeddings locaux, 926 passages SEC de trois sociétés, 51 questions annotées dont 18 réservées, six contrôles d’isolation réussis. Sur les 18, précision au rang 1 de 55,56 % et rappel à 5 de 72,22 % en hybride, contre 50 % et 62,50 % en sémantique seule. Rappel des candidats à 20 de 88,89 %. Latence hybride médiane 162 ms, p95 319 ms sur cette machine, hors génération. |
| Contexte RAG | Rejeu du contexte sur résultats enregistrés. Parmi les passages pertinents du top 5, 14/17 conservés contre 10/17 avant sur la partie réservée, 20/24 contre 9/24 en développement. Cela mesure les extraits transmis, pas la qualité de la réponse générée. |
| AWS | Le 22 décembre, profil `eu.amazon.nova-lite-v1:0` actif en `eu-west-3`. Modèle `amazon.nova-lite-v1:0` autorisé et disponibilité, droits et accord signalés disponibles par les API de métadonnées. Aucun appel Converse facturé. Le transport et la sélection d’outils sont testés sur réponses simulées. L’invocation IAM effective, le coût et la qualité sur Nova restent à mesurer. [Fiche AWS](https://docs.aws.amazon.com/bedrock/latest/userguide/model-card-amazon-nova-lite.html). |

## Lancement

1. Suivre le [README](README.md) avec Java 25, Node 22.13+ et Python 3.13. Créer le fichier local d’environnement à partir de l’exemple en conservant les secrets existants. Démarrer PostgreSQL avec `docker compose up -d --wait postgres`. Spring applique Flyway. Vérifier la migration V26. Ne pas réinitialiser une base existante.
2. Dans les deux terminaux serveur, injecter le même `SAPIO_CHAT_SERVICE_KEY` aléatoire de 32 à 256 caractères ASCII visibles. Obligatoire y compris en boucle locale. Ne pas transmettre cette clé au navigateur. Garder FastAPI et les endpoints internes hors du proxy public.
3. Dans `ai-service`, installer `requirements.txt` dans le venv. Sur le poste de développement, `aws sso login --profile sapio-dev`, puis `BEDROCK_AWS_PROFILE=sapio-dev .venv/bin/python -m uvicorn app.main:app --host 127.0.0.1 --port 18000`. En production, utiliser le rôle IAM. `/health` vérifie le processus et `/ready` les métadonnées.
4. Dans `backend`, exporter les variables DB indiquées dans le README puis lancer `SPRING_PROFILES_ACTIVE=dev LEARN_DRAFT_PREVIEW=true AI_SERVICE_BASE_URL=http://127.0.0.1:18000 ./mvnw spring-boot:run`. Dans `frontend`, `npm ci` puis `npm run dev`. Ouvrir `http://localhost:3001`, se connecter, choisir une entreprise puis Sapio AI.
5. Les options nécessitent des données et permissions réelles. Voir les [contrats Spring](backend/README.md), le [service IA](ai-service/README.md) et [Deep Research](DEEP_RESEARCH.md). Pour SEC, importer l’annuaire avec un contact autorisé, puis sélectionner `SAPIO_AI_FINANCIAL_PROVIDER=sec`, `SAPIO_FINANCIAL_TOOLS_ENABLED=true`, l’URL interne `FINANCIAL_API_BASE_URL` et une clé financière commune. Les outils Learn utilisent ce canal et `SAPIO_LEARN_TOOLS_ENABLED=true`. Pour le RAG, utiliser le modèle local `qwen3-embedding:0.6b`, sa révision exacte, les paramètres de stockage privés et `SAPIO_DOCUMENT_SEARCH_ENABLED=true` dans les services concernés. Activer uniquement les versions complètes et autorisées.
6. Contrôles reproductibles selon les fichiers modifiés, depuis leur service respectif. `.venv/bin/python -m pytest -q tests/test_scope_platform.py tests/test_chat.py tests/test_financial_tools.py tests/test_parallel_web.py tests/test_evidence_routing.py`, `./mvnw -Dtest=ConversationStreamingTest,PlatformRouterTest,PlatformGuidanceTest,FinancialReadTest test`, `npm test`, `npm run build -- --webpack`. Le guide [d’évaluation](ai-service/app/evaluations/README.md) et les modules `app.evaluations.rag` et `app.evaluations.rag_context` couvrent le corpus de référence. Les tests de migration utilisent Docker et pgvector.

## Définition de fin

DONE signifie implémenté et vérifié dans le périmètre indiqué. PARTIEL signale une couverture ou preuve manquante. BLOQUÉ indique une validation externe non réalisée.

| Critère | Statut | Portée |
|---|---|---|
| Audit, correction et simplification | DONE | Contrats et routage unifiés, aucun nouvel agent |
| Contexte de plateforme | DONE | Navigation, changement d’entreprise, ratio, refus et expiration testés |
| Spécialisation finance et Sapio | DONE | Filtrage local du chat et du plan de recherche |
| Hors périmètre | PARTIEL | Refus testés sur l’échantillon, robustesse ouverte aux paraphrases non couvertes |
| Agents et outils | PARTIEL | Contrats et décisions testés, fournisseurs externes et recherche longue non validés en direct |
| Fonctionnalités IA existantes | PARTIEL | Génération distante et reprise complète de Deep Research à vérifier |
| RAG | PARTIEL | Chaîne documentaire et isolation vérifiées sur SEC, génération finale non évaluée et Learn non publié |
| Origine des données | DONE | Propriétés de provenance et citations testées sur sources prises en charge |
| Intégration Next, Spring, FastAPI | PARTIEL | Client testé séparément, Spring → FastAPI réel, navigateur complet à confirmer |
| Historique et contexte | DONE | Rejeu, isolation et changement de page couverts |
| Chargement, SSE et erreurs | DONE | Contrats, états et interruptions couverts par tests |
| Sécurité et isolation | DONE | Clé interne, propriétaire, accès refusés et séparation documentaire dans les scénarios vérifiés |
| Coût et latence | PARTIEL | Parcours directs sans modèle, mesures de retrieval, aucune mesure de facturation Nova |
| Simulations et TODO bloquants | PARTIEL | Aucun faux fournisseur de production ajouté. Sources optionnelles et autorisations restent nécessaires |
| Tests pertinents | DONE | Résultats ciblés ci-dessus, build Webpack valide |
| Documentation | DONE | Guides et bilan actualisés |
| Invocation Bedrock et évaluation générative réelles | BLOQUÉ | Aucun budget d’inférence explicitement autorisé, vérification limitée aux métadonnées |

**Limite de clôture.** Le transfert local ne constitue pas un feu vert de production. Avant ouverture des fonctions optionnelles, vérifier un petit jeu synthétique facturable autorisé sur Nova, la chaîne navigateur authentifiée et la reprise de Deep Research sur sa base isolée. Conserver les restrictions de publication et de licence actuelles.
