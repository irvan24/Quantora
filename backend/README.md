# Sapio AI conversation API

## Rate limits and quotas

Auth POSTs stay on the existing IP and email limiters. Other routes use a per-user limit when authenticated and a per-IP limit otherwise, including `GET /api/auth/me`. Chat messages, Deep Research, web searches and document analyses use persistent PostgreSQL counters keyed by Free or Pro. Replaying the same `clientMessageId` does not consume a second unit. One generation slot is held per user across chat and Deep Research. Failed chats keep the message charge and still record observed paid tools. A retry records paid tools for the new attempt. When remaining web or document quota is 0, those tools are withheld before FastAPI runs, and the remaining web count is sent so a turn cannot exceed it. `GET /api/users/me/usage` returns consumption, limits and reset times. A 429 includes `Retry-After` when the reset is known. Client IP comes from `getRemoteAddr()` after the trusted proxy strategy rewrites it.


## Phase 1

All endpoints require the existing Spring Security authentication. Spring derives
the owner from the authenticated principal. A valid UUID for a missing or
inaccessible conversation returns the same `404` body.

| Method and path | Request | Success |
| --- | --- | --- |
| `POST /api/conversations` | `{"title":"Research notes"}` | `201`, conversation |
| `GET /api/conversations` | Optional `page`, `size`, `q` | `200`, page of conversations |
| `GET /api/conversations/{conversationId}` | UUID in path | `200`, conversation |
| `PATCH /api/conversations/{conversationId}` | `{"title":"Investment thesis"}` | `200`, updated conversation |
| `DELETE /api/conversations/{conversationId}` | UUID in path | `204`, empty body |
| `GET /api/conversations/{conversationId}/messages` | Optional `page`, `size` | `200`, page of messages |

A conversation has `id`, `title`, `createdAt` and `updatedAt`. A message has
`id`, `conversationId`, `role` (`USER` or `ASSISTANT`), `content`, `createdAt`,
`sequenceNumber` and a nullable `clientMessageId`. IDs are UUID strings.
Timestamps are ISO 8601 UTC strings, and sequence numbers start at 1.
The owner ID is omitted from both responses.

A page has `items`, `page`, `size`, `totalItems`, `totalPages` and `hasNext`.
Page numbering starts at 0. The defaults are page 0 and size 20, and size
must be 1–100. The database offset must fit in a signed 32-bit integer.
Conversations sort by descending activity timestamp, then descending UUID.
Creating, renaming or appending a message counts as activity. Messages sort
by ascending sequence number. Conversation search is a case-insensitive
literal substring match on the caller's titles. Blank searches return the
unfiltered page.

Titles are trimmed and must contain 1–160 characters. Search strings are
trimmed and capped at 160 characters. Invalid inputs return `400`. Invalid
title bodies return `{"message":"Validation failed","errors":{"title":"…"}}`.
Other errors use the standard `{"message":"…"}` body, including `401` for
unauthenticated requests and `404` with `Conversation not found` for missing
or inaccessible conversations.

The internal user-message append operation reuses an existing message when
its client ID and content match. Reusing the same key with changed content
causes a conflict. Assistant appends are internal and have no client ID.
All appends lock the parent conversation while allocating the next sequence.
The message's text is preserved as supplied after validating that it is
nonblank. An exact retry leaves the sequence and activity timestamp unchanged.

## Phase 2 authenticated streaming

`POST /api/conversations/messages/stream` accepts JSON and returns
`text/event-stream; charset=UTF-8` on acceptance.

```json
{
  "conversationId": null,
  "clientMessageId": "c1b5494f-b79b-443e-8f25-f15b44289bfa",
  "content": "What is free cash flow?"
}
```

Omit `conversationId` or use `null` on the first send. Supply the returned
UUID when continuing an existing conversation. Keep the required
`clientMessageId` stable across retries of the same logical submission. The
content must be nonblank, at most 8,000 UTF-16 code units, and free of NUL
characters. Spring derives the title from the first user message by collapsing
whitespace and truncating it to 160 UTF-16 code units without splitting a
surrogate pair. The browser does not control the owner, role, history or
system prompt.

| Event | JSON data | Meaning |
| --- | --- | --- |
| `accepted` | `{"conversationId":"…","userMessageId":"…","clientMessageId":"…","title":"…"}` | The conversation and user message are committed. |
| `delta` | `{"text":"…"}` | Append this exact fragment to the in-progress assistant answer. |
| `done` | `{"conversationId":"…","assistantMessageId":"…","replayed":false}` | The full assistant response is committed. A completed retry sets `replayed` to `true` and sends no deltas. |
| `error` | `{"code":"AI_SERVICE_UNAVAILABLE","detail":"The AI service is temporarily unavailable","retryable":true}` | Terminal failure. The accepted user message remains stored. |

SSE frames end with a blank line. While waiting for upstream data, Spring can
send comment heartbeats (`: keepalive`), which clients should ignore. Spring
flushes each frame and sends `Cache-Control: no-store, no-transform` and
`X-Accel-Buffering: no`. A reverse proxy must also permit streaming.

Before opening the stream, Spring returns its standard JSON errors even if
the request accepts SSE. Typical statuses are `400` for invalid input,
`401` for unauthenticated requests, `404` for missing or inaccessible
conversations, `409` for a conflicting key or ongoing generation, and
`500` if the request cannot be prepared or persisted.
Spring opens the stream immediately after committing the user message, so
upstream connection failures, upstream HTTP/SSE errors and generation
timeouts are delivered as SSE errors. Codes are `AI_SERVICE_UNAVAILABLE`,
`GENERATION_TIMEOUT`, `UPSTREAM_ERROR`, `INVALID_UPSTREAM_RESPONSE`,
`PERSISTENCE_FAILED` and `INTERNAL_ERROR`. An early EOF, invalid frame or
empty final answer is an upstream failure. The assistant answer is capped
at 100,000 UTF-16 code units.

### Persistence and retry policy

- Flyway V12 adds `conversation_submissions` with a unique
  `(user_id, client_message_id)` key, associated conversation and message IDs,
  state, lease expiry and an attempt ID. PostgreSQL also enforces at most one
  `RUNNING` submission per conversation using a partial unique index.
  Deleting a conversation or account removes its submissions.
- A short transaction locks the account and conversation as needed,
  creates or reuses the submission and user message, and reads the context.
  Generation runs outside that transaction. A second transaction commits the
  assistant message and marks the submission complete before emitting `done`.
  Failure releases the attempt in a separate transaction and leaves the
  accepted user message in place. Partial assistant text is never persisted.
- The same key and content can retry a failed or disconnected attempt.
  Reusing a key with changed content or an incompatible conversation returns
  `409`. A completed retry returns the original IDs through `accepted`
  and `done`. Reload persisted history to display the original answer.
- An attempt lease lasts the configured generation timeout plus 15 seconds.
  After expiry, the next request can reclaim the slot, including following
  a restart. The attempt ID prevents an old producer from committing to a newer
  attempt. If a browser disconnects during commit, the response might already
  be durable. Reload history or replay the key to reconcile.

### Upstream and context configuration

| Environment variable | Default | Purpose |
| --- | --- | --- |
| `AI_SERVICE_BASE_URL` | `http://127.0.0.1:18000` | Internal FastAPI base URL |
| `AI_SERVICE_CONNECT_TIMEOUT` | `3s` | Connection timeout |
| `AI_SERVICE_GENERATION_TIMEOUT` | `310s` | Overall Spring deadline, including the wait for FastAPI headers |
| `AI_CONTEXT_MESSAGE_LIMIT` | `20` | Maximum recent persisted messages considered |

Keep the Spring deadline above FastAPI's hard streaming limit
(`LLM_STREAM_MAX_SECONDS`, 300 seconds by default) so FastAPI can report
a timeout first. FastAPI also stops a stream after `LLM_TIMEOUT_SECONDS`
without text (60 seconds by default).

Spring sends a bounded chronological suffix ending at the submitted user
message. An orphaned assistant reply at the beginning is omitted. FastAPI
applies the Qwen3 token budget to this candidate history. A FastAPI HTTP 422
becomes a non-retryable `CONTEXT_BUDGET_EXCEEDED` SSE error after `accepted`. A retry of an older failed submission
uses its original history boundary. A completed answer is appended when it
is committed.

The bridge uses the existing Spring MVC servlet stack and JDK HTTP client.
A virtual thread incrementally reads upstream SSE over HTTP/1.1 into a bounded
queue. An independent deadline closes the upstream HTTP exchange even if a
browser write stalls. On a browser write failure, heartbeat write failure or
generation timeout, Spring
closes the upstream body and interrupts the reader. Disconnect detection
depends on the servlet container and any intermediary proxies. Spring can
cancel its upstream HTTP request, but cannot guarantee that Bedrock has stopped
computing. Each live downstream stream occupies one servlet request thread.

### Authenticated local examples

Start FastAPI with Bedrock configured, then point Spring to the FastAPI URL and start it
with the `dev` profile. Set `ACCESS_TOKEN` to the access token from the
existing login endpoint. The examples use `jq` to build the JSON request.

```sh
export BASE_URL=http://localhost:8080
export CLIENT_MESSAGE_ID="$(uuidgen)"
jq -n --arg key "$CLIENT_MESSAGE_ID" --arg text "Explain index funds." \
  '{clientMessageId:$key,content:$text}' |
curl -N "$BASE_URL/api/conversations/messages/stream" \
  -H "Authorization: Bearer $ACCESS_TOKEN" \
  -H 'Content-Type: application/json' -H 'Accept: text/event-stream' --data-binary @-

# Set CONVERSATION_ID to the UUID returned in accepted.
export NEXT_MESSAGE_ID="$(uuidgen)"
jq -n --arg id "$CONVERSATION_ID" --arg key "$NEXT_MESSAGE_ID" --arg text "Give an example." \
  '{conversationId:$id,clientMessageId:$key,content:$text}' |
curl -N "$BASE_URL/api/conversations/messages/stream" \
  -H "Authorization: Bearer $ACCESS_TOKEN" \
  -H 'Content-Type: application/json' -H 'Accept: text/event-stream' --data-binary @-
```

### Phase 3 integration

Use authenticated `fetch` with `AbortController`, preserve the submission
key and check the status and content type before reading the response body.
Decode UTF-8 incrementally and split complete SSE frames across arbitrary
network chunks. On `accepted`, reconcile the optimistic user message and
update the conversation route using its persisted ID. Keep the same stream
alive across this initial route change. Append `delta` fragments only to
that conversation. On `done`, reconcile the persisted assistant ID.
On a completed replay, reload messages. On `error`, cancellation or EOF
without a terminal event, retain the accepted user message, discard the
partial assistant draft and offer retry under the same key. Abort obsolete
streams when switching conversations. The frontend connects to Spring only.

### Corrélation des générations

Spring émet un UUID dans `X-Request-ID` et le transmet à FastAPI. Les logs
`ai_generation` des deux services se recoupent avec `request_id`. La durée
Spring inclut la préparation, le relais et la persistance. Le TTFT Spring
s’arrête à la réception du premier fragment de texte en provenance de
FastAPI, sans inclure le rendu navigateur. Une reprise déjà terminée est
journalisée avec `outcome=replayed` et sans appel Bedrock. Les compteurs de
tokens mesurés sont dans le log FastAPI. Aucun compteur de tokens n’est
extrapolé depuis la taille du texte.

## Internal Sapio AI financial reads

Spring remains the only holder of FMP credentials and the only service
that contacts FMP. The opt-in internal API uses the existing FMP adapter
and cache decorator with separate keys for strict projections. The public
instrument API retains its existing composite and fallback behavior.

| Private POST route | JSON fields |
| --- | --- |
| `/internal/ai/financial/search` | `query` (2–64 chars), optional exact `exchange`, optional `limit` (1–5, default 5) |
| `/internal/ai/financial/profile` | Exact `symbol`, optional `exchange`; includes identity, sector, industry and bounded description |
| `/internal/ai/financial/statements` | Exact `symbol`, optional `exchange`, `period` (`annual` or `quarterly`), one `metric`, optional `fiscalYear`, optional `limit` (1–3, default 3) |

All reads require `X-Financial-Service-Key`, `X-Financial-Grant`,
`X-Request-ID`, and the advancing `X-Financial-Sequence` header.
Use a random secret of at least 32 bytes, held in process environments or
a secret manager. The per-attempt grant is randomly generated, bound to
Spring's request ID and generation deadline, revoked when the relay closes,
and allows up to five reads. Each sequence is accepted once. Grant state
lives in the Spring process that opened the generation. Use a single private
Spring instance for this setup or arrange affinity before scaling it.
Never forward these headers through public proxies. Keep Spring's internal
interface and FastAPI off the public network and use protected transport
between hosts. Browser credentials alone cannot authorize an internal read.

The JSON response is `{status, provider, retrievedAt, data}` with source time
taken when Spring fetched the batch. Search reports `ambiguous_listing` for
multiple matching candidates, even when the response limit hides some.
Statements carry an exact listing and row-level provenance attributes.
Reported amounts are decimal strings in original reporting currency, at
scale 1. No currency conversion or implicit millions. The allowlist is
`revenue`, `net_income`, `total_assets`, `total_liabilities`,
`operating_cash_flow` and `capital_expenditure`. The latter preserves
the provider's sign. Each maps to its corresponding directly supplied FMP
statement field. Statement dates and fiscal labels come from the provider.
A missing fiscal year or filing date is null. A missing numeric value is
null with `missing_metric`, while a reported zero is `"0"`. Ratios are
outside this API. Calculator percent results use percentage points
(`25` means 25%). No automatic annual, quarterly or TTM substitution.

Errors use `{error}`. This includes `not_found` (404), `ambiguous_listing`
and `ambiguous_period` (409), `invalid_input` and `invalid_period_or_metric`
(400), `not_authorized` (403), `rate_limited` (429) and
`provider_unavailable` (503). Successful searches can report no candidates,
and statement responses can report missing metrics. `stale_data` means the
snapshot was retrieved over 24 hours earlier, a guard when using long
cache TTLs. Retrieval time gives no guarantee about whether a filing is
the latest restatement.

The opt-in enables Spring virtual threads so the outbound conversation relay
does not consume the fixed platform-worker pool needed for the return read.
There are four concurrent financial callbacks, a separate per-provider cap
of 12 in-flight JSON requests, and a configurable per-process FMP fixed-window
limit (`FMP_REQUESTS_PER_MINUTE`, 240 by default). Actual JSON requests
count, including public instrument requests and their existing fallbacks;
cache hits do not. An upstream 429 triggers a one-minute FMP cooldown.
Financial callbacks go directly to the cache and provider, without entering
the chat service or its database transactions. A cold lightweight profile
uses one FMP call instead of six for the existing composite profile. A cold
statement request uses up to one identity call and one statement call for
the metric's dataset. Repeat reads can cost zero provider calls.

Keep the feature off for public traffic until FMP usage rights for AI,
attribution, caching, retained chat responses, redistribution and derived
outputs are confirmed. Confirm the provider's actual request limits and
test concurrency, deployed routing, cancellation and authorization before
production. The local limiter is per JVM and requires no billing ledger.

## Sapio AI platform navigation and page context

Spring owns the feature registry and resolves Learn resources from the Content Studio metadata. For local draft preview, run Spring with the `dev` profile and set `LEARN_DRAFT_PREVIEW=true` on both Spring and the Next.js dev server. The standard local checkout can use the sibling `content-studio` directory. For deployment, mount the same read-only editorial snapshot in both runtimes and set `SAPIO_PLATFORM_CONTENT_ROOT` to its absolute path in each. The snapshot must contain published subjects, modules and lessons. Missing or unpublished content is unavailable. Company context requires one exact listing from the configured provider or, when financial tools are disabled, the local SEC directory. A page may name a metric but contains no observed value. `done.contextStatus` reports `validated` or `unavailable` for submitted references. Configure the same `SAPIO_CHAT_SERVICE_KEY` (32–256 visible ASCII characters) in Spring and FastAPI. It is required even on loopback. A restricted upstream answer suppresses suggested cards.

An optional `platformContext` on `POST /api/conversations/messages/stream` describes the originating page. Spring checks the resource and the authenticated user before forwarding minimal page metadata to the private FastAPI service. A thesis reference verifies ownership without transmitting the thesis text. Keep FastAPI on the internal network.

The existing SSE `accepted`, `delta`, `done` and `error` events retain their meanings. `done` may also carry `components` for its `assistantMessageId`, for example `[{"type":"learning_card","resourceId":"learn:understanding-investing"}]`. Supported types are `learning_card`, `feature_card`, `company_card` and `suggested_action`. Completed assistant messages persist the references and expose them in conversation history, which also restores cards on an idempotent replay. Next.js resolves each reference with authenticated `GET /api/platform/resource?id=…` and hides resources that return 404. Persisted references contain no navigation URL or private research data.

Spring records routing, whether inference was used, elapsed duration and component count. FastAPI keeps its existing inference and provider-token telemetry. Registry lookups and rejected contexts do not log supplied identifiers or message text.

## RAG vector storage and retrieval

Local Compose uses PostgreSQL 17 with pgvector 0.8.2. For an existing Compose database, take a `pg_dump` backup and verify that it can be read before running `docker compose up -d --no-deps postgres` under the same Compose project. Keep the existing named volume. For other deployments, install pgvector for the existing PostgreSQL major version and allow the Flyway migration role to create the extension, or have a database administrator create it before startup. Flyway V17 enables the extension and creates the storage tables.

Each internal RAG endpoint requires `X-Rag-Storage-Service-Key`. Set the same dedicated `SAPIO_RAG_STORAGE_SERVICE_KEY` (at least 32 bytes) in Spring and FastAPI, and set `RAG_STORAGE_BASE_URL` to Spring's private URL in FastAPI. Keep these routes off public proxies. Grant the key to trusted workers authorized to attest ownership, publication status and permission to store excerpts, and to assert authenticated user IDs for private reads.

`POST /internal/ai/rag/index` takes the ingestion `document` and `chunk` JSON schemas, an `owner_id` (null for eligible public Learn material), `storage_authorized: true`, an `embedding` identity (provider, model, model_revision, dimensions and preprocessing_version), and 1–32 `chunks` entries of `{chunk, vector}`. Supply an immutable model revision such as an Ollama digest. The response returns `documentKey`, `chunksInserted` and `embeddingsInserted`. Each batch is atomic and identical retries are no-ops. Conflicting writes return HTTP 409. Batches for the same document can be submitted separately within the 512 KiB request limit. External sources require an active private owner, and stored private documents are removed on account deletion. Vectors are stored as float32 with 1024 dimensions.

Flyway V18 adds explicit version activation. Once every batch succeeds, call `POST /internal/ai/rag/activate` with `owner_id`, `document_id`, `document_version`, the full `embedding` identity and `expected_chunk_count` from the complete ingestion result. Spring checks contiguous ordinals and nonzero embeddings for that identity, then atomically switches the active version in the same owner scope. Success returns HTTP 204 and an incomplete version returns HTTP 409. Versions already present when V18 is applied require explicit activation.

`POST /internal/ai/rag/search` accepts a query `vector`, its full `embedding` identity, optional `top_k` and an optional `filters` object. Set `owner_id` only from authenticated backend context. Omitting it or supplying null searches public Learn material. With an active owner ID, the search also includes that owner's private documents. Exact string filters can be combined using `source_id`, `document_id`, `format`, `subject`, `module`, `lesson` and `kind`. Configure `rag.retrieval.default-top-k` (8) and `rag.retrieval.max-top-k` (32 by default, up to 100).

Search checks version activation, visibility and complete coverage by the query's embedding identity before ranking. Results contain chunk text, pgvector cosine distance, cosine similarity (one minus distance), and document and chunk provenance. Ties use a stable document and chunk order.

For hybrid retrieval, include `"mode": "hybrid"` and the original question as
`query` (up to 2,048 characters). Flyway V19 builds an English full-text GIN
index over existing and new chunk text. Each branch ranks the same eligible
corpus and contributes up to 64 candidates, or the requested top-K if larger.
Reciprocal Rank Fusion uses a constant of 60 and returns a separate `rrfScore`.
Cosine similarity, distance and provenance retain their existing fields. The
default mode is semantic. Both modes accept case-insensitive exact `company`
and `ticker` filters on the stored document origin.

## SEC EDGAR company catalog

- Flyway V21 adds SEC issuer, listing, and refresh tables. Issuers are keyed by CIK. Listing identity uses CIK, ticker, and normalized exchange, retaining collisions so callers can detect ambiguity. No user-owned records were rewritten.
- Global search and Research use the PostgreSQL-only routes `GET /api/instruments?source=sec&q=...`, `GET /api/instruments/catalog` (name/ticker, exchange, page, size), and `GET /api/instruments/catalog/lookup` (bounded exact symbols for recent visits). The existing `GET /api/instruments?q=...` remains the explicit legacy lookup for Portfolio. Company details, quotes, statements, and AI continue using the configured legacy adapter. The provider interfaces separate catalog reads, statements, and historical price responsibilities.
- For the first import, configure Spring with `SEC_CATALOG_REFRESH_ENABLED=true` and `SEC_CATALOG_USER_AGENT="Organization monitored-email@example.com"`, replacing the example with the operator's real organization and monitored contact. Restart Spring after Flyway V21. The importer attempts startup refresh shortly after boot, polls hourly, and refreshes a healthy snapshot roughly daily. PostgreSQL coordinates normal refresh attempts across instances. Disabled refresh still allows reads from a previously imported catalog. Before the first successful import catalog endpoints return 503.
- The importer reads the official SEC exchange association file. It validates shape, values, and size before transactional replacement. PostgreSQL readers see a complete prior or replacement snapshot. Issues are logged and leave the last valid snapshot readable. An exceptional contraction needs operator review. Distinct share-class symbols remain distinct. Ambiguous symbols and listings the current ticker route cannot represent stay visible without ticker-only navigation or watchlist actions.
- Exchange is the only discovery facet verified by this feed. The feed supplies no sector, country, trading currency, instrument type, prices, or logos. Catalog surfaces use initials directly without resolving a logo through the FMP-backed profile endpoint. Catalog requests have no FMP fallback.
- Next: verify production coverage with the operator's SEC contact, then add a separate SEC Submissions and Company Facts adapter with filing provenance and versioned concept mappings. Defer listing-aware portfolio/watchlist keys and historical-price provider selection.

## SEC EDGAR financial fundamentals

- Set `SAPIO_FUNDAMENTALS_PROVIDER=sec` on Spring after the catalog has been populated. The default `legacy` selects the existing adapter explicitly. SEC mode resolves an exact, unambiguous listing to CIK and reads SEC Submissions and Company Facts. Overview and Financials keep the existing contracts, with additive statement evidence, shares outstanding, and retrieval timestamps. SEC instrument quotes and price series are unavailable until there is an approved source with compatible listing and currency metadata. The existing chart still consumes the legacy price series in legacy mode. Sapio AI and Portfolio's provider paths were not migrated.
- Coverage is standard, consolidated US-GAAP tags from recent 10-K/10-Q filings and amendments. It includes revenue, cost and gross profit, operating/net income, reported basic and diluted EPS, assets/liabilities/equity, cash and tagged debt components, operating cash, property/equipment capex, FCF, cash dividends, and reported issuer-level shares outstanding. Aggregate cash or debt and ratios remain null where components are absent. Shares outstanding are not inferred by class, and no market cap is calculated from them. Custom tags, dimensional segments, foreign forms/IFRS, older Submissions archive shards, and price-based ratios remain out of scope.
- For each observation, normalize dates and units and select a compatible filing and accession; conflicts in equally eligible facts leave the field blank. Quarterly flows may subtract matched fiscal-YTD inputs with identical concepts and units. Do not derive quarterly EPS by subtraction. TTM uses four contiguous quarters for additive metrics; when that window is incomplete, the Overview falls back to the latest FY basis. Operating, gross and net margins, ROE where applicable, debt/equity, current ratio, and annual growth are derived from complete inputs.
- One shared SEC HTTP client in Spring uses the configured operator User-Agent, two in-flight transfers and at least 350 ms between starts. SEC 403/429 responses put the client into a cooldown. Keep SEC traffic in one Spring worker for now or coordinate the aggregate request budget before enabling multiple replicas. The issuer cache coalesces cold lookups within the process, refreshes after six hours, backs off failures, and can serve last-good results for up to 48 hours after retrieval. Nothing automatically falls back to FMP.
- Validation used the configured operator contact to download the official live catalog and issuer JSON. The Spring refresh job imported 10,344 listings and 7,941 issuers into isolated PostgreSQL. Research pagination, NASDAQ filtering, NVIDIA search, and global Microsoft search were checked against this import in a local browser preview. Apple FY2025, Microsoft FY2025, and NVIDIA FY2026 normalized revenue and operating cash flow matched the respective official 10-Ks. NVIDIA FY2026 combines property/equipment and intangible purchases in one tag, so pure PP&E capex and the corresponding FCF remain unavailable. Four focused normalization checks passed. The running backend connected through a database tunnel and was not switched or restarted; enable SEC explicitly in the intended environment.

## SEC-backed Sapio AI financial tools

- Set `SAPIO_AI_FINANCIAL_PROVIDER=sec` on Spring to select SEC for standard chat, Deep Research, and financial instrument context. Keep `SAPIO_FINANCIAL_TOOLS_ENABLED=true`, the existing Spring-to-FastAPI private address and matching financial service key, and the existing per-mode feature flags and grants. V21 must be applied and the SEC catalog populated. Provide the configured operator contact through `SEC_CATALOG_USER_AGENT`. The app-facing `SAPIO_FUNDAMENTALS_PROVIDER` is separate and may stay on `legacy`; if both select SEC, they share the same issuer cache. The default AI selection is `legacy`, which uses the existing configured market data adapter. SEC never falls back to FMP.
- The same three financial tools and callback routes use one provider-neutral Spring contract. SEC search and profile use the catalog. Statement calls use the resolved CIK and the existing SEC annual/quarterly normalization. Exchange qualifies ticker collisions, and unresolved ambiguity returns the existing status. Grants, sequence checks, concurrency limits, context budgets, and stale-result handling retain their existing policy.
- The supported metrics remain revenue, net income, total assets/liabilities, operating cash flow, and PP&E capital expenditure. Unsupported forms, absent tags or periods, and observations that cannot be tied to a validated filing are returned as unavailable. SEC profile data only contains verified catalog identity fields. Quotes, TTM tool requests, macro data, and new metric families remain out of scope. The existing generic calculator still handles user-requested percentage changes from comparable evidence; SEC observation calculations remain in Spring.
- SEC evidence includes CIK, accession, form, filing date, XBRL taxonomy/tag, observation dates, currency/unit, and validated official filing links. A derived quarter retains its input filings. Spring and the frontend validate the relationship between the issuer/accession and the URL. Existing linkless FMP citations and evidence identifiers remain supported. There is no history migration.
- Validation covered Spring grants and provider behavior, standard chat and Deep Research evidence, and a cross-language round trip with real Apple fiscal-quarter observations from the isolated SEC catalog. NVIDIA FY2026 pure PP&E capex remained unavailable. The running backend and its tunneled database were not touched. Remaining work includes deployment verification with an approved test account, broader SEC coverage, and a licensed historical price provider.

### Optional Learn tools in Sapio AI

Set `SAPIO_LEARN_TOOLS_ENABLED=true` on Spring to enable catalogue search and
model-selected Learn cards in the classic chat. FastAPI uses the existing
`FINANCIAL_API_BASE_URL` and matching `SAPIO_FINANCIAL_SERVICE_KEY` to call
Spring. The feature flag defaults to off. This setting does not enable
financial reads or change catalogue visibility. For local draft validation,
use Spring's `dev` profile with the existing `LEARN_DRAFT_PREVIEW=true` setting.
