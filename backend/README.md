# Sapio AI conversation API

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
| `AI_CONTEXT_CHARACTER_BUDGET` | `24000` | Context content budget in UTF-16 code units |

Keep the Spring deadline above FastAPI's hard streaming limit
(`LLM_STREAM_MAX_SECONDS`, 300 seconds by default) so FastAPI can report
a timeout first. FastAPI also stops a stream after `LLM_TIMEOUT_SECONDS`
without text (60 seconds by default).

Spring reads a bounded chronological suffix ending at the submitted user
message. The current message appears exactly once, even when it exceeds a
smaller configured context budget. An orphaned assistant reply at the
beginning of a truncated suffix is omitted. This budget estimates text size,
not model tokens or prompt overhead. A retry of an older failed submission
uses its original history boundary. A completed answer is appended when it
is committed.

The bridge uses the existing Spring MVC servlet stack and JDK HTTP client.
A virtual thread incrementally reads upstream SSE over HTTP/1.1 into a bounded
queue. An independent deadline closes the upstream HTTP exchange even if a
browser write stalls. On a browser write failure, heartbeat write failure or
generation timeout, Spring
closes the upstream body and interrupts the reader. Disconnect detection
depends on the servlet container and any intermediary proxies. Spring can
cancel its upstream HTTP request, but cannot guarantee that Ollama has stopped
computing. Each live downstream stream occupies one servlet request thread.

### Authenticated local examples

Start FastAPI and Ollama, then point Spring to the FastAPI URL and start it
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
journalisée avec `outcome=replayed` et sans appel Ollama. Les compteurs de
tokens mesurés sont dans le log FastAPI. Aucun compteur de tokens n’est
extrapolé depuis la taille du texte.
