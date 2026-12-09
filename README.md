# Quantora

Education-first investing workspace: a Next.js client and a Spring Boot API.

## Run Sapio AI locally

Use Java 25, Node 22 (`frontend/.nvmrc`), Python 3.13, Docker Compose and
native Ollama. On Apple Silicon keep Ollama native.

1. Copy the root `.env.example` to `.env` and choose a local PostgreSQL
   password. From the repository root run `docker compose up -d --wait postgres`.
   The existing Compose file publishes 5432 and 5433. If either bind conflicts,
   free the port or use an existing local PostgreSQL and set Spring's
   connection variables explicitly.
2. Start the native Ollama app or run `ollama serve` in its own terminal.
   Install the model with `ollama pull qwen3:8b`. Ollama listens on 11434 by default.
3. In `ai-service`, create a venv with `python3.13 -m venv .venv`, install with
   `.venv/bin/python -m pip install -r requirements.txt`, and optionally copy
   that directory's `.env.example` to `.env`. FastAPI downloads the pinned Qwen3
   tokenizer on first chat use. See the [AI service instructions](ai-service/README.md)
   for preloading it on a machine that will run offline. Start FastAPI with
   `.venv/bin/python -m uvicorn app.main:app --host 127.0.0.1 --port 18000`.
   Check `curl -fsS http://127.0.0.1:18000/ready`.
4. In `backend`, export `SPRING_PROFILES_ACTIVE=dev`,
   `AI_SERVICE_BASE_URL=http://127.0.0.1:18000`, `DB_URL` (for example
   `jdbc:postgresql://127.0.0.1:5433/quantora`), `DB_USERNAME` and
   `DB_PASSWORD`. Match the Compose values. The root `.env` is read by
   Compose, so export Spring's settings in the terminal running it.
   Run `./mvnw spring-boot:run`. Flyway runs on startup. Check
   `curl -fsS http://127.0.0.1:8080/actuator/health`.
5. In `frontend`, run `npm ci` and `npm run dev`. Optionally copy
   `.env.example` to `.env.local` and set `API_URL` if Spring is on a different
   port. Open [Sapio AI](http://localhost:3001/sapio-ai) after sign-in and onboarding.

Keep Ollama and FastAPI on loopback for local development. Spring's streaming
deadline defaults to 310 seconds, above FastAPI's 300-second hard limit and
60-second text inactivity limit. Update the two limits together if overridden.
The per-service READMEs describe the HTTP contracts, metadata and additional
settings. PostgreSQL integration tests use Docker through Testcontainers.

## Clean checkout checks

Run `./mvnw test` from `backend`, `npm ci`, `npm test`, `npm run lint`,
`npm exec -- next typegen`, `npm exec -- tsc --noEmit --incremental false` and `npm run build` from
`frontend`, and `python -m pip check` plus `python -m pytest -q` in the
Python environment. Frontend builds need network access for the configured
fonts. The Python tests mock Ollama. Keep local `.env` files, database data,
model weights, build output and dependency directories out of version control.

## Sapio AI reliability

The [AI Reliability Policy](AI_RELIABILITY_POLICY.md) defines the
non-advisory contract, current implementation gaps and release roadmap.

The [AI Usage & Monetization Policy](AI_USAGE_MONETIZATION_POLICY.md) covers
provisional plans, resource budgets and economic scenarios.
