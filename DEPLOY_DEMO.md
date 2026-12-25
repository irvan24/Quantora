# Déploiement public de Sapio AI Demo

Branche : `experiment/lucille-prelude-ictus`. Cette pile est isolée de la plateforme principale. Elle conserve DeepSeek V4.1 Flash via DeepInfra, la boucle d’outils, le RAG hybride avec reranking, Parallel, SEC EDGAR, les citations, la mémoire conversationnelle, le SSE, les sessions anonymes et les plafonds de consommation.

Aucun hébergeur n’a été souscrit et aucun appel fournisseur payant n’a été lancé pour préparer ces fichiers.

## Architecture

| Service | Rôle | Exposition |
| --- | --- | --- |
| Next.js sur Vercel | Interface publique de la démo | Public |
| Spring Boot sur Railway | Auth anonyme, quotas, SSE, SEC, RAG storage | Public HTTPS |
| FastAPI sur Railway | DeepSeek, outils, embeddings, reranking | Réseau privé Railway uniquement |
| DeepInfra | DeepSeek V4.1 Flash 1214, `Qwen/Qwen3-Embedding-0.6B`, `Qwen/Qwen3-Reranker-0.6B` | Sortie serveur |
| Neon PostgreSQL + pgvector | Comptes invités, conversations, index RAG | Privé, SSL obligatoire |
| Parallel, SEC, FMP | Sources externes | Sortie serveur |

Ollama et le reranker local restent disponibles pour le développement. Ils ne font plus partie de l’image ni de la configuration de production.

Les embeddings restent à 1 024 dimensions. L’identité d’index est `(provider, model, model_revision, preprocessing_version)`. Un index Ollama et un index DeepInfra coexistent. La réindexation du corpus SEC public est idempotente et ne détruit pas le corpus existant.

## Ressources visées

Cible : Spring Boot et FastAPI chacun sous 512 Mo de RAM si la mesure le permet, sans dégrader le RAG. Un worker Uvicorn, pool Hikari de 5 connexions, GC série, `MaxRAMPercentage=70`. Le catalogue SEC n’est pas rafraîchi en tâche de fond par défaut, afin de laisser Railway mettre les services en veille.

Les mesures réelles de cette préparation sont indiquées dans le compte rendu de session. Elles priment sur toute estimation.

## Compatibilité Vercel / Railway / Neon

**Vercel Hobby** héberge uniquement le frontend de démo. Les rewrites `/api/*` vers Spring conservent le cookie first-party. Le SSE fonctionne sur le runtime Node. Hobby plafonne une requête à 300 s, aligné sur `LLM_STREAM_MAX_SECONDS=300`. `API_URL`, `NEXT_PUBLIC_AUTH_COOKIES=true` et `NEXT_PUBLIC_SAPIO_PUBLIC_DEMO=true` doivent être définis **avant** le build.

**Neon Free** convient à la base : PostgreSQL 18 sur le projet `sapio`, `CREATE EXTENSION vector`, SSL obligatoire. L’API accepte `DATABASE_URL` en `postgres://` et le convertit en JDBC avec `sslmode=require`. Flyway doit utiliser la connexion directe (`DATABASE_URL_UNPOOLED`) : le pooler Neon est en mode transaction et ne conserve pas les verrous de session. Une instance Railway unique peut aussi prendre cette URL directe, avec `DB_POOL_SIZE=5`. Le compute Neon se met en veille après 5 minutes d’inactivité ; Hikari attend jusqu’à 30 s le réveil.

**Railway** n’expose publiquement que Spring Boot. FastAPI écoute sur le réseau privé (`*.railway.internal`) et n’accepte que les appels authentifiés par `SAPIO_CHAT_SERVICE_KEY`. Ne pas générer de domaine public pour FastAPI.

La veille Railway réduit le coût d’une démo peu fréquentée. Un réveil ajoute un délai au premier accès. Aucun abonnement n’a été pris.

## Variables et secrets

Utiliser [`.env.demo.example`](.env.demo.example). Générer des clés distinctes pour `JWT_SECRET`, `SAPIO_CHAT_SERVICE_KEY`, `SAPIO_FINANCIAL_SERVICE_KEY` et `SAPIO_RAG_STORAGE_SERVICE_KEY`. Ne jamais placer `DEEPINFRA_API_KEY`, `PARALLEL_API_KEY`, `FMP_API_KEY` ou `RESEND_API_KEY` dans Vercel côté navigateur, ni dans Git.

### Vercel

- `API_URL` = URL HTTPS publique de Spring
- `NEXT_PUBLIC_AUTH_COOKIES=true`
- `NEXT_PUBLIC_SAPIO_PUBLIC_DEMO=true`

### Railway — Spring Boot

- `SPRING_PROFILES_ACTIVE=prod`
- `SAPIO_PUBLIC_DEMO=true`
- `DATABASE_URL` Neon avec SSL. Préférer `DATABASE_URL_UNPOOLED` pour Flyway et pour une seule instance Spring
- `JWT_SECRET`, `FRONTEND_PUBLIC_URL`, `CORS_ALLOWED_ORIGINS`
- `AUTH_COOKIES_ENABLED=true`, `AUTH_COOKIES_SECURE=true`
- `AI_SERVICE_BASE_URL=http://<fastapi>.railway.internal:18000`
- `SAPIO_CHAT_SERVICE_KEY`, `SAPIO_FINANCIAL_SERVICE_KEY`, `SAPIO_RAG_STORAGE_SERVICE_KEY`
- `SAPIO_DOCUMENT_SEARCH_ENABLED=true`
- `SAPIO_QUOTA_ENABLED=true` et les plafonds `SAPIO_DEMO_*`
- `SEC_CATALOG_USER_AGENT`, `SEC_CATALOG_REFRESH_ENABLED=false`
- `FMP_API_KEY` si les lectures FMP sont activées
- `FORWARD_HEADERS_STRATEGY=native`

### Railway — FastAPI

- `SAPIO_PUBLIC_DEMO=true`, `SAPIO_RUNTIME=production`, `LLM_PROVIDER=deepinfra`
- `DEEPINFRA_API_KEY`
- `EMBEDDING_PROVIDER=deepinfra`, `EMBEDDING_DIMENSIONS=1024`
- `EMBEDDING_MODEL_REVISION=deepinfra-qwen3-embedding-0.6b-1024-v1`
- `RERANKER_PROVIDER=deepinfra`, `SAPIO_DOCUMENT_RERANKING_ENABLED=true`
- `SAPIO_DOCUMENT_SEARCH_ENABLED=true`
- `SAPIO_EXTERNAL_DOCUMENT_PROCESSING=false`
- `SAPIO_CHAT_SERVICE_KEY`, `SAPIO_FINANCIAL_SERVICE_KEY`, `SAPIO_RAG_STORAGE_SERVICE_KEY`
- `FINANCIAL_API_BASE_URL=http://<spring>.railway.internal:8080`
- `RAG_STORAGE_BASE_URL=http://<spring>.railway.internal:8080`
- `PARALLEL_API_KEY`, `PARALLEL_WEB_ENABLED=true`
- `LANGSMITH_TRACING=false`, `SAPIO_CITATION_DIAGNOSTIC=false`

Les documents privés ne partent pas vers DeepInfra sans `SAPIO_EXTERNAL_DOCUMENT_PROCESSING=true`. La démo n’indexe que des dépôts SEC EDGAR publics, dont le stockage, la réutilisation et le traitement externe sont autorisés. Les leçons Learn restent hors du RAG de démo.

Les invités anonymes suivent les plafonds `SAPIO_DEMO_*`, y compris la création répétée de sessions par IP et les plafonds globaux de chat, web et documents.

Avec `SAPIO_PUBLIC_DEMO=true`, Spring Boot démarre sans `RESEND_API_KEY` ni expéditeur Resend vérifié. L’inscription, la vérification d’adresse e-mail et la réinitialisation du mot de passe répondent alors 404. Les sessions anonymes, les quotas et l’isolation des conversations restent actifs. Hors démo (`SAPIO_PUBLIC_DEMO=false`), la production continue d’exiger `MAIL_PROVIDER=resend`, `RESEND_API_KEY` et un expéditeur vérifié distinct de `onboarding@resend.dev`.

## Index RAG public

Le chat de démo lit uniquement le corpus SEC public partagé (`owner_id` nul, `source_id=sec-edgar`). Les documents privés d’un compte et les leçons Learn ne sont pas visibles depuis une session anonyme.

Les dépôts EDGAR sont des informations publiques. La SEC indique qu’elles peuvent être copiées et redistribuées. Vérifier malgré tout le stockage Neon, la réutilisation dans la démo et l’envoi du texte public à DeepInfra avant d’indexer.

Estimer d’abord, sans embeddings :

```bash
cd ai-service
SEC_CATALOG_USER_AGENT="Sapio Demo monitored-email@example.com" \
python -m app.ingestion.public_filings --authorized --estimate
```

Après le premier démarrage de Spring et Neon, indexer les derniers 10-K :

```bash
cd ai-service
SEC_CATALOG_USER_AGENT="Sapio Demo monitored-email@example.com" \
EMBEDDING_PROVIDER=deepinfra DEEPINFRA_API_KEY=... \
EMBEDDING_MODEL_REVISION=deepinfra-qwen3-embedding-0.6b-1024-v1 \
RAG_STORAGE_BASE_URL=https://<spring-public-or-tunnel> \
SAPIO_RAG_STORAGE_SERVICE_KEY=... \
python -m app.ingestion.public_filings --authorized
```

Univers initial : AAPL, MSFT, NVDA, GOOGL, AMZN, META, JPM, V, MA, NKE, KO, MCD, TSLA, BA, JNJ, PFE. `--form 10-Q` (ou `8-K`, `20-F`, `DEF 14A`) réutilise le même pipeline. Relancer la commande ignore un dépôt déjà indexé avec la même accession et la même identité d’embedding. Un 10-K plus récent désactive le précédent pour le même ticker et le même formulaire. Un 10-K/A n’est retenu que s’il contient encore le corps du rapport annuel ; un amendement partiel laisse le 10-K d’origine. Un ancien index Ollama reste en base sous son identité distincte.

Estimation locale du 25 décembre 2026, sans embeddings : 16 documents, 9 957 chunks, 2 564 786 tokens, 61,7 Mo de HTML, environ 61 Mo de stockage texte+vecteurs, environ 0,026 USD d’embeddings DeepInfra à 0,010 USD / million de tokens. Relancer `--estimate` avant l’indexation réelle.

Sans index, `search_documents` reste vide ; SEC EDGAR, Parallel et les outils financiers continuent de fonctionner.

`python -m app.ingestion.public_index` reste réservé aux dépôts SEC privés d’un propriétaire. Avec DeepInfra, il exige `SAPIO_EXTERNAL_DOCUMENT_PROCESSING=true`. `python -m app.ingestion.public_learn` reste disponible pour la plateforme principale et n’alimente pas la démo.

## Déploiement

1. Relier le projet Neon `sapio`, activer `vector`, appliquer Flyway avec l’URL directe SSL.
2. Créer un projet Railway. Déployer `backend/` puis `ai-service/` depuis cette branche, chacun avec son `Dockerfile` et son `railway.toml`.
3. Relier FastAPI uniquement en privé. Pointer Spring vers `http://<service FastAPI>.railway.internal:<PORT>`.
4. Injecter les secrets serveur. Vérifier `GET /actuator/health` et `GET /health`.
5. Estimer puis indexer le corpus SEC public avec `python -m app.ingestion.public_filings --authorized`.
6. Déployer `frontend/` sur Vercel avec les trois variables publiques, root `frontend`.
7. Vérifier une session invitée, un message SSE et l’isolation d’une seconde session.

Ne pas fusionner cette branche dans `main` pour cette démo.

## Vérifications hors ligne

```bash
# backend
./mvnw -q test
# frontend
npm run lint && npm run build
# ai-service
.venv/bin/python -m pytest -q
```

Les tests utilisent des fournisseurs simulés. `GET /ready` interroge le catalogue DeepInfra sans génération. Un smoke test de chat réel attend un budget fournisseur autorisé.
