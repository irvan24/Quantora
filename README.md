# Quantora

Education-first investing workspace: a Next.js client and a Spring Boot API.

## Run Sapio AI locally

See [historical AI handoff](https://github.com/irvan24/Quantora/blob/0a87043950221204cf8398b14ad344498943594c/HANDOFF_AI.md) for the architecture, validation results,
release limits and the configuration of optional tools. Use Java 25, Node 22.13+,
Python 3.13 and Docker Compose.

1. Copy the root `.env.example` to `.env` and set a local PostgreSQL password.
   Run `docker compose up -d --wait postgres`. The Compose file publishes 5432
   and 5433. Use an isolated local database for tests.
2. Chat uses Amazon Bedrock. For development run `aws sso login --profile sapio-dev`
   and export `BEDROCK_AWS_PROFILE=sapio-dev` in the FastAPI shell. Use an IAM
   role in production. The default profile is `eu.amazon.nova-lite-v1:0` in `eu-west-3`.
   Set the same dedicated `SAPIO_CHAT_SERVICE_KEY` in Spring and FastAPI, required
   even on loopback. Keep FastAPI private. Ollama is optional for local document embeddings.
3. In `ai-service`, run `python3.13 -m venv .venv` and
   `.venv/bin/python -m pip install -r requirements.txt`. See the
   [AI service instructions](ai-service/README.md) for the pinned tokenizer.
   Run `.venv/bin/python -m uvicorn app.main:app --host 127.0.0.1 --port 18000`.
   Check `curl -fsS http://127.0.0.1:18000/ready`. This checks metadata only.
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

Keep FastAPI and any local embedding server on loopback for local development. Spring's streaming
deadline defaults to 310 seconds, above FastAPI's 300-second hard limit and
60-second text inactivity limit. Update the two limits together if overridden.
The per-service READMEs describe the HTTP contracts, metadata and additional
settings. PostgreSQL integration tests use Docker through Testcontainers.

## Clean checkout checks

Run `./mvnw test` from `backend`, `npm ci`, `npm test`, `npm run lint`,
`npm exec -- next typegen`, `npm exec -- tsc --noEmit --incremental false` and `npm run build` from
`frontend`, and `python -m pip check` plus `python -m pytest -q tests` in the
Python environment. Frontend builds need network access for the configured
fonts. The Python tests simulate the Bedrock transport. Keep local `.env` files, database data,
model weights, build output and dependency directories out of version control.

## Sapio AI reliability

The [AI Reliability Policy (historical snapshot)](https://github.com/irvan24/Quantora/blob/0a87043950221204cf8398b14ad344498943594c/AI_RELIABILITY_POLICY.md) defines the
non-advisory contract, current implementation gaps and release roadmap.

The [AI Usage & Monetization Policy (historical snapshot)](https://github.com/irvan24/Quantora/blob/0a87043950221204cf8398b14ad344498943594c/AI_USAGE_MONETIZATION_POLICY.md) covers
provisional plans, resource budgets and economic scenarios.

The historical [project handoff](https://github.com/irvan24/Quantora/blob/0a87043950221204cf8398b14ad344498943594c/HANDOFF.md), [Deep Research design](https://github.com/irvan24/Quantora/blob/0a87043950221204cf8398b14ad344498943594c/DEEP_RESEARCH.md) and [economy-data notes](https://github.com/irvan24/Quantora/blob/0a87043950221204cf8398b14ad344498943594c/backend/ECONOMY.md) remain available at the last pre-cleanup commit. Historical notes are not current deployment instructions.
