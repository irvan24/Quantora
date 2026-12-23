# Sapios Deep Research V1

Internal development feature. It is disabled by default on Spring and FastAPI. The
composer exposes the mode after the authenticated Spring capability check. Normal
chat still uses its existing endpoint and budget.

## Architecture and runtime

Spring owns the run, authenticated user, conversation, idempotency key and attempt.
Flyway V20 adds run and progress records. The user question and final report use
the existing conversation messages, repository, citation format and rendering.
Each attempt receives a server-generated request ID and fresh request-bound
document and financial grants. FastAPI requires a separate internal service key.
The checkpoint thread is the Spring-generated run UUID. The browser has no
checkpoint API.

FastAPI compiles one LangGraph StateGraph per process. The structured planner
validates a bounded plan, then dispatches independent tasks using Send. The
parallel research node calls existing read-only tools. A deterministic reducer
merges findings and task outcomes. Verification checks eligibility, dates,
task coverage and comparable financial observations. A conditional edge can
perform a targeted extraction or public filing lookup, subject to the same
budget. The synthesizer packs only eligible excerpts. Claims need supported
aliases and literal numeric evidence. A bounded semantic review then checks
claim support and advice. Citation validation runs before Spring receives the
buffered report. Contradictory structured observations are shown with their
citations without choosing a value.

The Python code is in `ai-service/app/workflows/deep_research/`. Spring ownership,
worker and endpoint code is in `backend/src/main/java/com/quantora/backend/research/`.
The composer, progress panel and API client are under `frontend/src/`.

## Endpoints and progress

- `GET /api/research/capabilities` returns the authenticated feature flag.
- `POST /api/research` starts a run with `clientMessageId`, `content`, and an optional `conversationId`.
- `GET /api/research/{id}` returns status. `GET /api/research/conversation/{id}` restores the latest run for a conversation.
- `GET /api/research/{id}/events` replays stored SSE progress and accepts `Last-Event-ID` or `after`.
- `GET /api/research/{id}/report` returns the persisted assistant message and citations.
- `POST /api/research/{id}/cancel` cancels active work. `POST /api/research/{id}/resume` claims an eligible interrupted run.
- Spring calls private `POST /internal/research/stream` on FastAPI.

Version 1 events are `accepted`, `plan`, `task_started`, `task_completed`,
`task_failed`, `source`, `verification`, `progress`, `done`, `error`,
`cancelled` and `status`. Reports become visible after Spring atomically
publishes the conversation message and terminal run state. The browser
reconnects automatically while observing a run, and can reconnect manually
after repeated failures. An observer disconnect leaves the run active.
Cancellation wins if it acquires the run row before the final publication transaction.

## Budget and recovery

Per run defaults are six tasks, two research iterations, graph recursion limit
16, three model calls, 14,000 input and 2,600 output tokens, and 3,800 model context
tokens per call subject to the existing model window. Five financial reads,
three document searches, two web searches, one extraction, and two calculator
calls are allowed. Two independent tasks and two runs may operate concurrently
per FastAPI process. Spring limits starts to three per user per rolling 24 hours,
one active run per user, a 150-second absolute deadline and up to three attempts.
Spring also limits its local workers. These are development controls.

The isolated PostgreSQL ledger reserves work before invocation and reconciles
reported model tokens. The default estimated incremental provider ceiling is
3,000 micro-USD. Parallel uses its existing list-price estimate. FMP remains
subject to existing quotas and can be assigned a scenario cost with
`SAPIO_DEEP_RESEARCH_FINANCIAL_COST_MICROUSD`. A zero value means no FMP estimate
was configured. Actual provider billing is outside this ledger.

An 18-second Spring lease detects lost workers and is renewed during execution.
A PostgreSQL session lock prevents concurrent graph execution for the same
thread. Synchronous checkpoints preserve completed steps and retained evidence.
After a crash, an external operation that was charged but whose result was
never checkpointed can be lost. That reservation is retained and the same
operation is skipped on recovery. A cancellation or disconnect can leave an
already accepted upstream request billable. Spring fences publication by attempt
ID and persists the report only once. If a conversation or account is deleted,
Spring removes its runs and progress. Checkpoint copies need separate retention
cleanup as described below.

## Local startup

1. Use the existing PostgreSQL server. Provision a separate development database
   for checkpoints with a migration role and an application role. As the migration
   role, create schema `sapio_checkpoints`. Use the migration connection only for the
   setup command. The worker needs connection access, schema usage and table
   SELECT, INSERT, UPDATE and DELETE in this schema. It needs no Spring database
   credentials and no schema creation permission. Grant permissions on future
   checkpointer tables when upgrading its library.
2. Install updated AI requirements. Set `SAPIO_DEEP_RESEARCH_SETUP_DSN` to the migration
   DSN and run `python -m app.workflows.deep_research.setup` from `ai-service`.
   Both the setup and worker DSNs need `search_path=sapio_checkpoints`, for example
   `options=-csearch_path%3Dsapio_checkpoints` in the DSN query string. Set
   `SAPIO_DEEP_RESEARCH_CHECKPOINT_DSN` to the worker DSN in FastAPI only.
3. Set `SAPIO_DEEP_RESEARCH_ENABLED=true` and the same dedicated
   `SAPIO_DEEP_RESEARCH_SERVICE_KEY` of at least 32 bytes in Spring and FastAPI.
   Spring applies V20 on startup. Configure Bedrock for chat and start Ollama only for local embeddings. The planner checks financial scope before inference. Each run uses its own explicit question.
   Keep the private FastAPI endpoint off public proxies. Reuse the existing
   authenticated document and financial flags and credentials. Parallel also needs
   `SAPIO_DEEP_RESEARCH_WEB_ENABLED=true` on FastAPI. Leave it off unless paid
   public research is intended.

   Use separate terminals with each service's development environment loaded.

   ```sh
   # Repository root
   docker compose up -d postgres
   # ai-service/
   .venv/bin/python -m uvicorn app.main:app --host 127.0.0.1 --port 18000
   # backend/
   SPRING_PROFILES_ACTIVE=dev AI_SERVICE_BASE_URL=http://127.0.0.1:18000 ./mvnw spring-boot:run
   # frontend/
   npm run dev
   ```

4. Sign in to Sapio AI and choose Deep Research in the composer. For local
   retention cleanup, the schema operator can run
   `python -m app.workflows.deep_research.setup --prune-expired-hours 24` after
   reviewing the applicable retention policy. Each invocation removes up to
   100 expired threads and their budget records.

## Known limitations

Only lightweight implementation checks were performed. PostgreSQL execution and
recovery, end-to-end browser behavior, and live FMP and Parallel paths still need
dedicated validation. Evidence-relevance and release review use the existing
generation model and do not establish factual correctness. Currency conversions
and exact cross-provider contradiction matching are outside V1. Current public
web evidence with missing or old publication dates is withheld. A process
restart can interrupt runs and requires user-initiated recovery before their
original deadline. Before synthesis and publication, a grant-bound lookup
rechecks active document versions and passage visibility without embedding or
ranking. Checkpoint removal on
account deletion is operator-managed. Keep the feature internal until these
limitations and the [RAG release gates](ai-service/app/evaluations/RAG_ROUTING_RESULTS.md)
are addressed.

Upstream references for the graph integration are the official
[LangGraph checkpoint documentation](https://docs.langchain.com/oss/python/langgraph/persistence)
and [custom streaming documentation](https://docs.langchain.com/oss/python/langgraph/streaming).
