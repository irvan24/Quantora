# Quantora frontend

Next.js app for Quantora. The Spring Boot API is proxied through `/api`.

```bash
cp .env.example .env.local
npm install
npm run dev
```

Open http://localhost:3001 (port 3001 to avoid a local conflict on 3000).

## Sapio AI en local

Depuis la racine du dépôt, démarrer PostgreSQL avec `docker compose up -d --wait postgres`.
La configuration Compose utilise le fichier `.env` local. Les identifiants
`DB_USERNAME` et `DB_PASSWORD` de Spring doivent correspondre à ceux de PostgreSQL.
Utiliser `DB_URL=jdbc:postgresql://127.0.0.1:5433/quantora` si le port 5432
est déjà occupé et que le conteneur expose aussi le port 5433.

Suivre le [guide Bedrock et API privée](../HANDOFF_AI.md). Depuis `ai-service`,
lancer le service FastAPI dans son environnement Python installé.

```sh
.venv/bin/python -m uvicorn app.main:app --host 127.0.0.1 --port 18000
```

Depuis `backend`, lancer Spring Boot. Flyway applique les migrations
requises au démarrage.

```sh
SPRING_PROFILES_ACTIVE=dev AI_SERVICE_BASE_URL=http://127.0.0.1:18000 ./mvnw spring-boot:run
```

Depuis `frontend`, lancer `npm run dev` et ouvrir
[localhost:3001/sapio-ai](http://localhost:3001/sapio-ai) après connexion et
onboarding. Le proxy Next.js utilise `http://localhost:8080` par défaut.
`API_URL` permet de choisir une autre adresse Spring. Le navigateur
communique avec Spring via `/api`.

### Flux, reprise et pagination

Le layout partagé des deux routes Sapio AI conserve le flux pendant que
`accepted` remplace l’adresse de la nouvelle conversation par son URL.
Changer de conversation annule la lecture du flux précédent. Le receveur
SSE lit le corps avec le client authentifié et assemble les trames UTF-8
sans attendre la fin de la réponse HTTP.

Spring fournit l’historique des messages par ordre croissant. Le frontend
lit la première page en taille 25 pour connaître la pagination et, si
nécessaire, lit directement la dernière page. Les pages précédentes sont
chargées à la demande en conservant la position de défilement. Ce parcours
utilise le contrat existant de Spring.

La reprise conserve la même clé de soumission. Le stockage de session de
l’onglet contient les identifiants, une empreinte et la date de la tentative,
sans texte de conversation. Les tentatives stockées sont ignorées après
24 heures. Après actualisation, la reprise réutilise le texte du message si
celui-ci est déjà visible dans l’historique. Sinon, saisir le texte original
exactement pour reprendre en toute sécurité. Le contenu d’une réponse
partielle est écarté après interruption. Si le serveur avait fini de
persister la réponse, le rejeu recharge le résultat existant.

### Vérifications

`npm test` utilise le runner intégré de Node avec la prise en charge du
TypeScript. Utiliser Node 22.13 ou une version ultérieure. Exécuter également
`npm run lint`, `npm exec -- next typegen`, `npx tsc --noEmit --incremental false` et `npm run build`.
