# Déploiement public de Sapio AI Demo

Branche : `experiment/lucille-prelude-ictus`. Cette pile est isolée de la plateforme principale. Elle conserve DeepSeek V4.1 Flash via DeepInfra, la boucle d’outils, le RAG hybride avec reranking, Parallel, SEC EDGAR, les citations, la mémoire conversationnelle, le SSE, les sessions anonymes et les plafonds de consommation.

Aucun hébergeur n’a été souscrit et aucun appel fournisseur payant n’a été lancé pour préparer ces fichiers.

## Architecture conservée

| Service | Rôle | Exposition |
| --- | --- | --- |
| Next.js | Interface et proxy `/api/*` | Public |
| Spring Boot | Auth anonyme, quotas, SSE, SEC, RAG storage | Public HTTPS |
| FastAPI | DeepSeek, outils, embeddings client, reranker | Privé uniquement |
| Ollama | `qwen3-embedding:0.6b`, 1024 dimensions | Privé uniquement |
| PostgreSQL 17 + pgvector | Comptes invités, conversations, index RAG | Privé, Neon en production |

Les modèles et fournisseurs restent ceux du code actuel : DeepSeek V4.1 Flash 1214, Qwen3 Embedding 0.6B, Qwen3-Reranker-0.6B, Parallel, SEC EDGAR, FMP derrière `MarketDataClient`.

## Ressources réellement nécessaires

Mesures locales déjà relevées : rerank CPU ~3,5–3,8 s à chaud, premier chargement ~14 s ; embedding Ollama ~1,7 s à froid puis ~40 ms. Pas de GPU.

| Charge | CPU | RAM | Disque |
| --- | --- | --- | --- |
| Spring Boot Java 25 | 1 vCPU | 768 Mo–1 Go | image ~250 Mo |
| FastAPI + tokenizer | 1 vCPU | 512–768 Mo | image ~1,5 Go hors Torch |
| Reranker Qwen3 0.6B CPU | 1–2 vCPU pendant le score | +1,5–2,5 Go une fois chargé | cache HF ~1,2–2 Go |
| Ollama + `qwen3-embedding:0.6b` | 1–2 vCPU | 1–2 Go | image ~3,3 Go compressée + modèle ~0,6–1 Go |
| Next.js | 0,5 vCPU | 256–512 Mo | image ~200 Mo |
| PostgreSQL + pgvector, corpus Learn public | 0,5–1 vCPU | 1–2 Go | 1 Go minimum, 5 Go confortables |

Total recommandé pour une démo toujours active : **4 vCPU, 8 Go RAM, 40 Go disque**. 16 Go RAM laisse de la marge si le reranker et Ollama restent chargés ensemble.

Neon Free fournit pgvector 0.8.x et PostgreSQL 17. Le plafond de 1 Go par projet suffit pour un corpus Learn public borné. Un index SEC large le dépassera.

## Compatibilité Railway / Neon / Vercel

**Vercel Hobby** peut héberger le frontend. Les rewrites `/api/*` vers Spring conservent le cookie first-party. Le SSE fonctionne sur le runtime Node. Hobby plafonne une requête à 300 s, aligné sur `LLM_STREAM_MAX_SECONDS=300`. `API_URL`, `NEXT_PUBLIC_AUTH_COOKIES=true` et `NEXT_PUBLIC_SAPIO_PUBLIC_DEMO=true` doivent être définis **avant** le build.

**Neon Free** convient à la base : PostgreSQL 17, `CREATE EXTENSION vector`, SSL obligatoire. L’API accepte `DATABASE_URL` en `postgres://` et le convertit en JDBC. Le scale-to-zero après 5 minutes ajoute un délai au premier accès. 100 CU-hours et 5 Go d’egress mensuels bornent une démo peu fréquentée.

**Railway Free ne peut pas héberger l’architecture actuelle.** Blocages précis :

1. **0,5 Go RAM et 1 vCPU par service.** Spring seul tient à peine ; FastAPI + reranker et Ollama dépassent ce plafond dès le chargement des poids.
2. **3 services maximum.** Il faut Spring, FastAPI et Ollama. Le frontend irait sur Vercel et la base sur Neon, mais les trois processus IA/API saturent déjà le quota.
3. **Image limitée à 4 Go.** L’image Ollama officielle fait déjà ~3,3 Go compressée ; l’image FastAPI avec Torch CPU et le reranker s’en approche ou la dépasse.
4. **Disque éphémère 1 Go et volume 0,5 Go.** Insuffisant pour le cache Hugging Face du reranker et les modèles Ollama.
5. **Veille après 5–10 minutes.** Un réveil recharge le reranker et l’embedding, casse le SSE en cours et rend la démo inutilisable.
6. **Crédit mensuel de 5 USD.** 500 Mo de RAM allumés en continu consomment déjà ce crédit pour un seul service.

Railway Hobby lève RAM, images et veille, mais la RAM est facturée 10 USD/Go/mois. La pile complète toujours active dépasse largement les 5 USD inclus. Ce n’est pas un hébergement gratuit, et aucune souscription n’a été faite.

## Solution économique proposée

Conserver Vercel pour Next.js et Neon pour PostgreSQL. Placer Spring, FastAPI et Ollama sur un VPS unique, par exemple **Hetzner CX32** (4 vCPU, 8 Go RAM, 80 Go NVMe, environ 8,50 EUR HT/mois) ou **CX42** (8 vCPU, 16 Go RAM) si le reranker et Ollama restent résidents. Un reverse proxy TLS termine HTTPS. FastAPI et Ollama restent sur le réseau privé Docker.

Cette solution ne change ni les modèles, ni le tool calling, ni le RAG. Elle demande un accord explicite avant toute location.

Les fichiers `backend/Dockerfile`, `ai-service/Dockerfile`, `ai-service/Dockerfile.ollama`, `frontend/Dockerfile` et `docker-compose.demo.yml` permettent aussi un essai local de la pile, ports liés à la boucle locale.

## Variables et secrets

Utiliser [`.env.demo.example`](.env.demo.example). Générer des clés distinctes pour `JWT_SECRET`, `SAPIO_CHAT_SERVICE_KEY`, `SAPIO_FINANCIAL_SERVICE_KEY` et `SAPIO_RAG_STORAGE_SERVICE_KEY`. Ne jamais placer `DEEPINFRA_API_KEY`, `PARALLEL_API_KEY`, `FMP_API_KEY` ou `RESEND_API_KEY` dans Vercel côté navigateur, ni dans Git.

Obligatoire en production :

- `SPRING_PROFILES_ACTIVE=prod`
- `SAPIO_PUBLIC_DEMO=true` et `LLM_PROVIDER=deepinfra`
- `SAPIO_RUNTIME=production`, `SAPIO_CITATION_DIAGNOSTIC=false`, `LANGSMITH_TRACING=false`
- `FRONTEND_PUBLIC_URL` et `CORS_ALLOWED_ORIGINS` en HTTPS
- `RESEND_API_KEY` et un `RESEND_FROM_EMAIL` vérifié
- `SEC_CATALOG_USER_AGENT` avec un contact réel
- FastAPI joignable seulement depuis Spring

Les invités anonymes suivent les plafonds `SAPIO_DEMO_*`, y compris 20 analyses documentaires par IP et par mois, afin que le RAG et `inspect_filing` restent disponibles. Les zéros du plan Free ne s’appliquent plus à ces sessions.

## Index RAG public

Le chat de démo ne lit que les contenus Learn publiés, approuvés et indexés comme publics. Après le premier démarrage, indexer ce corpus avec l’outil existant `python -m app.ingestion.public_index --authorized`, la même révision d’embedding que le service, et `SAPIO_RAG_STORAGE_SERVICE_KEY`. Sans index, `search_documents` reste vide ; SEC, Parallel et les outils financiers continuent de fonctionner.

## Vérifications hors ligne

```bash
# backend
./mvnw -q test
# frontend
npm test && npm run lint && npm run build
# ai-service
.venv/bin/python -m pytest -q
```

`GET /actuator/health` et `GET /health` contrôlent les processus. `GET /ready` interroge le catalogue DeepInfra sans génération. Un smoke test de chat réel attend un budget fournisseur autorisé.
