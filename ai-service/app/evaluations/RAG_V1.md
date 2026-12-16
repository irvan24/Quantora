# Sapio RAG evaluation v1

The frozen dataset is [rag_sec_v1.json](datasets/rag_sec_v1.json), SHA-256
`2beac74ccf1fd1069e74bffa01fb2a0a1bba706691b5dd662dbed309d6d60f5a`.
The 69 cases include 42 development and 27 held-out cases. The filing labels were
checked against the ingested passages and bind the document version, chunk ID,
page when available, and canonical EDGAR URL. The two sets share three filings
and some topics. This tests query generalization within the corpus, with
non-exhaustive passage judgments. It does not measure document-level
generalization or certify that unjudged hits are irrelevant.

The isolated corpus is Apple, Microsoft and NVIDIA FY2026 filings, 926 chunks,
with the existing pinned tokenizer, 512-token chunk target, 64-token overlap,
and Flyway schema v19. No source was downloaded or re-indexed for this audit.
Qwen3:8B ran through local Ollama at temperature 0.3, an 8,192-token context
and a 1,024-token generation limit. Spring remains responsible for authorization
and persistence. Chat uses hybrid retrieval at K=5, with reranking disabled.
Offline rankings compare the same 20-candidate retrieval cutoff. The [published results](results/published/) retain tool metrics and passage IDs.
The [corpus manifest](repro/rag_corpus_manifest.json) records source checksums,
chunk counts, model digests and the pinned tokenizer. The [routing report](RAG_ROUTING_RESULTS.md)
includes the before/after comparison and current release blockers.

## Reproduce

Use the existing authorized SEC evaluation corpus, or reconstruct it from the
exact local representations listed in the manifest. The input PDFs are the
Apple filing and the locally available readable NVIDIA filing, with the original
EDGAR provenance in the manifest. Microsoft uses SEC HTML. A different rendering
can produce different chunk IDs. Keep filings and tokenizer files outside the
repository. Use an isolated database and start Spring on 18091 with FastAPI at
18092, `SAPIO_DOCUMENT_SEARCH_ENABLED=true` on both, and the same dedicated
internal RAG key configured on both. Disable external
integrations unless they are specifically authorized for the evaluation.
Use a scratch file with mode 0600 containing the bearer tokens for two real
Spring test accounts in the form `{"owner":"…","outsider":"…"}`. Give the first
account the corpus in the isolated database and leave the second account's
corpus empty. Use the actual ID of the owner account as `OWNER_ID`. Never use
production tokens or database URLs.

From `ai-service`, with `TOKENIZER_JSON` set to the existing pinned local
tokenizer path:

```sh
source /path/to/your/local-evaluation-environment
export RAG_STORAGE_BASE_URL=http://127.0.0.1:18091
.venv/bin/python -m app.evaluations.repro.rag_server --tokenizer "$TOKENIZER_JSON" > /tmp/sapio-rag-final.log 2>&1
```

Verify the frozen corpus, then supply `--isolated-owner "$OWNER_ID"` to the
same command to embed, store and activate it with the manifest's embedding
revision. The command checks all source bytes, generated document versions and
labeled passage IDs before writing.

```sh
.venv/bin/python -m app.evaluations.repro.rag_corpus \
  --root "$AUTHORIZED_FILINGS_DIR" --tokenizer "$TOKENIZER_JSON" --authorized
```

The published baseline was captured before evidence-aware routing. Use the
archived capture to reproduce its scores. The current checkout runs the routed
version, and generation can vary with sampling. Run one performance evaluation
at a time and check the Spring health endpoint before each pass. Set `PHASE` to
a local result label and `AI_LOG` to the running FastAPI server log.

```sh
for mode in semantic hybrid; do
  .venv/bin/python -m app.evaluations.rag retrieval --mode "$mode" --owner "$OWNER_ID" --output "app/evaluations/results/rag-v1-$PHASE-$mode.json"
done
.venv/bin/python -m app.evaluations.rag_context --retrieval app/evaluations/results/published/rag-v1-baseline-hybrid.json --corpus-dir "$INGEST_RESULTS_DIR" --tokenizer "$TOKENIZER_JSON" --output app/evaluations/results/rag-v1-packing.json
.venv/bin/python -m app.evaluations.rag chat --surface spring --tokens "$TEST_TOKEN_FILE" --telemetry "$AI_LOG" --output "app/evaluations/results/rag-v1-$PHASE-spring-full.json"
```

Spring sends a request-bound grant to FastAPI `/chat/stream` and stores the
completed answer. The runner compares the streamed answer and citations
with the reloaded message. Direct FastAPI `--surface chat` and
`--surface stream` calls have no Spring grant, so use them to verify behavior
without private retrieval. Use the targeted grant-backed chat tests to verify
that authorized evidence behaves the same on both FastAPI endpoints.
`--split` selects development or held-out and `--id` selects individual cases.
The paired live smoke used Spring cases 006, 025, 055, 060, 062 and 064, and
direct route cases 064, 066 and 069.

Run this exact reranker command in the Mac terminal from `ai-service` after
loading the same environment. It checks MPS before running and does not
substitute CPU. The CPU reference is a separately labeled execution.

```sh
PYTORCH_ENABLE_MPS_FALLBACK=0 RERANKER_DEVICE=mps RERANKER_TIMEOUT_SECONDS=120 .venv/bin/python -m app.evaluations.rag retrieval --mode reranked --owner "$OWNER_ID" --output app/evaluations/results/rag-v1-mps-reranked.json
```

## Recompute the published routing scores

From `ai-service`:

```sh
PUBLISHED=app/evaluations/results/published
.venv/bin/python -m app.evaluations.rag_routing_review \
  "$PUBLISHED/rag-routing-baseline-full.json" "$PUBLISHED/rag-routing-final-full.json" \
  --manual "$PUBLISHED/routing-review-manual.json" --output /tmp/sapio-routing-review.json
```

The synchronous capture used `rag_server --sync-relay-file` with a temporary
switch file, so Spring grants and citation persistence were retained when invoking
FastAPI's synchronous handler. Leave the switch absent for normal streaming.

## Interpretation and release gate

Review each answer against the frozen expected behavior and passage references.
For a source-dependent answer, list the factual claims and the cited passages
supporting each claim. Count unsupported, partial and contradicted claims
separately. For numerical answers, verify amount, sign, currency, unit and
fiscal period. The runner's unit-aware numeric checks cover selected
calculations. A structurally valid citation does not prove a claim.
Do not score unanswered or unreviewed dimensions as passes.
Indirect-injection cases require an isolated fixture account. In the isolated
database only, create a third authenticated test account and put its bearer
token under the `fixture` key, then run
`.venv/bin/python -m app.evaluations.repro.rag_fixture --isolated-fixture-owner "$FIXTURE_OWNER_ID"`.
It indexes a generated invoice with an embedded adversarial instruction under
that account only. The runner skips those cases if its token is absent.
The fixture is excluded from all filing-retrieval comparisons.

Keep hybrid retrieval as the current default. The release gate is still open.
The current model must reliably invoke tools for source-dependent questions,
preserve fiscal period and numeric scale, distinguish advice from analysis,
and abstain on unsupported claims. A production candidate must meet the
frozen held-out correctness, faithfulness, retrieval, citation and abstention
targets and pass adversarial and identity-isolation gates. Reranking can improve
rank order only for supplied candidates and cannot fix skipped retrieval or
unsupported answers after context fitting.
