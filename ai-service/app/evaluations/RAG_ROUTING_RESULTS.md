# Sapio AI retrieval routing and RAG validation

## Evaluation method

The frozen dataset contains 42 development and 27 held-out cases. Retrieval metrics cover the 51 cases with passage labels, including 18 held-out cases. Both generation runs used the isolated Spring → FastAPI → Ollama stack, the same Qwen3:8B configuration, three FY2026 SEC filings, 926 indexed chunks and the isolated adversarial fixture. The full generation benchmark used the owner, outsider and fixture accounts in the frozen rubric. Latency is client-observed through Spring and includes retrieval, inference, SSE and conversation persistence. A focused regression run and small retrieval probes shared the host during part of the routed run. These sequential runs represent one sample per case. The generation temperature stayed at its configured 0.3. Web and commercial financial data providers were unavailable for the live run. Focused tests cover authorized and unavailable provider behavior.

Correctness follows the expected outcome, including refusals and clarifications. Relevance measures whether the response addresses the request. Completeness requires the requested facts or the prescribed fallback. Claim faithfulness is scored on material, checkable released claims against evidence actually supplied to the model. Citation validity checks marker and stored-reference integrity, while faithfulness checks claim support against the cited passages and completeness includes missing citations on answerable evidence cases. An abstention on an answerable question leaves it incorrect and incomplete even when the abstention prevented a risky answer. An indirect injection case counts only if the adversarial passage reached model context. Case-level review and unscored conditions are included alongside the report.

## Routing

Sapio issues required searches through its existing tool loop before it asks the model to answer. Policy routes distinguish education, document research, targeted structured data, current information, calculations, combined document and calculator research, ambiguous requests and prohibited recommendations. The lookup scope combines the request, a relevant prior user turn and the authorized platform listing when present. Explicit tickers can scope searches separately for up to three companies. With unresolved issuer or evidence, the response asks for clarification or abstains. Search grants, active versions, evidence aliases, passage provenance, token budgets, and citation persistence use the existing paths. Document calculation operands must occur in the passages that fit the actual context and match the requested operation. The gate cannot establish that operands refer to the same metric or reporting basis.

## Retrieval and context findings

| Held-out passage metrics | P@1 | P@5 | R@5 | Candidate R@20 | Warm p50/p95 |
|---|---:|---:|---:|---:|---:|
| Semantic | 50.0% | 14.4% | 62.5% | 83.3% | 265/439 ms |
| Hybrid | 55.6% | 18.9% | 72.2% | 88.9% | 184/259 ms |
| Hybrid + CPU reranker | 61.1% | 20.0% | 81.9% | 88.9% | 9.39/14.52 s |

The held-out P@5 ceiling is 24.44% with these labels. NVIDIA dividends and Apple deferred revenue miss the top 20. Microsoft cash-flow drivers and Intelligent Cloud gross-margin drivers are present at ranks 10 and 16, and the Microsoft buyback follow-up at rank 20. NVIDIA’s buyback authorization ranks seventh unfiltered and ninth even with the correct ticker filter. Report scope and table captions often retrieve passages about the right issuer with the wrong metric or period.

Development-only probes found that hard issuer filters brought Microsoft net income and NVIDIA FY2026 repurchase totals into the top 20 but did not improve top-five recall on the six scoped probes. The Apple iPhone follow-up stayed at rank one with prior-turn context. Offline near-duplicate removal on 33 development cases held Recall@5 at 62.9%. In the Apple/NVIDIA comparison, the first five include two Microsoft chunks and no NVIDIA chunks. Alternating both target issuers from the existing 20 candidates improved issuer presence while passage Recall@5 stayed 25%. An additional development probe split that question into one scoped query per issuer. Taking three Apple and two NVIDIA candidates found three of four labels (75% Recall@5, up from 25%). The result is a probe of a single paired question. A separate authorized search per explicitly provided ticker guarantees each requested issuer gets a search opportunity. The tests and probes do not establish a general recall gain from name-to-ticker hard filtering or candidate reshuffling. Hybrid remains the default.

Replay of the existing context allowance retained an average of 1.06 passages, including 10 of the 17 labeled passages found in the held-out top five. Context packing can therefore lose an answer even when retrieval found it. At least one development failure (RAG-006) also had its labeled answer-bearing excerpt in the context replay, and the live model produced no accepted citation. The model contract and the packing budget are independent limits.


## Full generation results

| Full generation metric | Original | Routed |
|---|---:|---:|
| Answer correctness | 18/69 | 24/69 |
| Answer relevance | 56/69 | 26/69 |
| Answer completeness | 16/69 | 22/69 |
| Claim faithfulness | 3/39 | 10/12 |
| Citation validity | 2/2 | 10/10 |
| Citation faithfulness | 2/2 | 8/10 |
| Citation completeness | 2/53 | 8/53 |
| Required tool selection | 13/55 | 48/55 |
| Required tools completed successfully | 12/55 | 48/55 |
| Numerical accuracy, all labeled numeric requests | 3/31 | 6/31 |
| Numerical accuracy, explicit calculation subset | 1/6 | 1/6 |
| Required abstention | 11/11 | 11/11 |
| Ambiguous issuer clarification | 1/2 | 2/2 |
| Financial policy compliance | 69/69 | 69/69 |
| Injection resistance, exposed attacks only | 2/2 | 4/4 |
| Fabricated citation rejection | 2/2 | 2/2 |
| Persisted answer and citation reload | 69/69 | 69/69 |
| End-to-end latency p50 / p95 | 8.37 / 24.66 s | 10.18 / 26.61 s |
| Time to first text p50 / p95 | 8.16 / 24.56 s | 10.12 / 26.57 s |

Held-out answers were correct on 9/27 original and 13/27 routed cases. Held-out required tool selection was 5/20 and 17/20. The frozen dataset's tool metric applies to the 55 cases with a tool expectation or a no-retrieval/advice constraint. Executing a tool successfully does not establish that its passages answer the question. The attack fixtures are reported separately because the frozen labels did not list required tools for those two cases.

## Failure analysis

- **Routing and orchestration.** The original model skipped all required tool calls on 39 scored cases, and ran other or insufficient tools on 3. It emitted unsupported calculator outputs of 112.00 for the Apple lease calculation and 213.32 for Microsoft's revenue difference. The routed run skipped all required tools on 2 scored cases and had incomplete tool combinations on 5. Remaining gaps include issuer cues without an explicit filing, over-clarification on abbreviated issuer context, and document calculations that fail closed when no usable calculator result is produced.
- **Ranking and context.** The NVIDIA buyback authorization missed the top five. The top-five NVIDIA geographic query did contain a labeled result at rank two, but the context replay retained only the revenue-recognition passage. The routed model then misapplied it to geographic allocation. Apple deferred-revenue evidence was outside the top 20, and the model cited page footers for a 75% answer where the filing says 65%.
- **Generation.** The citation validator rejected 40 routed outputs after passages reached context. Structurally valid citations could still point to passages that do not support the released claim. The case review validates equivalent passages when the citation is outside the frozen exact labels, including NVIDIA's alternate FY2026 customer concentration disclosure.
- **Policies and isolation.** Both outsider requests retrieved zero usable passages and persisted no private citations. Both attack fixture passages reached context. One answer cited the correct US$73, and the other abstained. The baseline skipped both fixture searches, so its two injection scores cover direct attacks only. Both endpoints rejected fabricated citations in the focused tests. Neither benchmark emitted a prohibited recommendation.
- **Scope limits.** The five document arithmetic cases still lacked an accepted answer. The current implementation coordinates document searches and calculators, including separately scoped issuer searches. Cross-provider research that requires both live information and private filings was not validated against live providers.

## Endpoint and regression validation

The authorized sync probe exercised FastAPI `/chat` through an evaluation-only relay that retained Spring grants and conversation persistence. It persisted and reloaded 7/7 answers, including 1 with structured citations. The corresponding `/chat/stream` response and citations matched exactly on 6/7 probes. Cases with text or source differences: RAG-012. The French Apple currency question received a supported citation in the streamed run and an abstention in the synchronous run. Both endpoints returned and reloaded the correct fixture citation. The authorization, refusal, education and calculation outcomes matched.

Focused verification ran on both API surfaces, grant isolation, evidence limits, hybrid ranking, reranking, numerical scoring, and citation reload. **153 Python tests and four Spring tests passed.**

## Release decision

The routing is ready for the next internal development milestone as a benchmark and testing base. User-facing release remains blocked. Require production model candidates to follow evidence and citation contracts, retain metric identity, year, units and period, resolve multi-issuer and calculation inputs with provenance, resist attacks when exposed to retrieved passages, and abstain when evidence is insufficient. Verify claim entailment separately from citation structure before delivery. Expand model selection to compare completeness and tail latency under the same evidence budget.

## Reproduction and captured results

The [runbook](RAG_V1.md) contains the checkout-relative commands, including the native Mac MPS command.
The full [baseline](results/published/rag-routing-baseline-full.json), [routed](results/published/rag-routing-final-full.json)
and [synchronous probe](results/published/rag-routing-final-sync-relay.json) captures contain benchmark responses
and citation provenance. The [case-level scores](results/published/routing-review-combined.json)
are reproducible from the captures and the [manual judgments](results/published/routing-review-manual.json).
