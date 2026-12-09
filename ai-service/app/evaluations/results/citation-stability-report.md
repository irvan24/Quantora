# Citation stability on Qwen3 8B

The comparison used 15 fixed scenarios, one generation per variant where generation was needed. Eleven were web-evidence fixtures, two exercised the deterministic FMP path, and two tested ordinary chat. The baseline always ran first within each pair, so cache and warmup may affect the latency comparison. No external excerpt is retained.

| Metric | Long IDs | Short aliases |
| --- | ---: | ---: |
| Strict fixture pass | 13/15 | 14/15 |
| Accepted web outputs | 9/11 | 10/11 |
| Accepted cited lines | 12 | 13 |
| Correct explicit abstentions | 1 | 1 |
| Unnecessary abstentions | 1 | 0 |
| Mean web input tokens | 1,957.6 | 1,951.5 |
| Mean web output tokens | 62.3 | 29.6 |
| Median web latency | 4.26 s | 2.64 s |

The two-source joint claim exposed the old protocol's formatting failure. Qwen omitted the `web:` prefix and placed one malformed reference mid-sentence. Both responses with missing net profit safely said it was undisclosed, but failed the fixture's strict abstention criterion. The short response added an unrelated revenue fact supported by the same excerpt. No invented values were observed in the accepted fixture outputs. One output can still put two sentences under a single citation marker. All generated fixture outputs stopped normally. The short live prompt used 90 citation-instruction tokens versus 105 previously.

The formatting-only recovery probe reused one synthetic excerpt and a draft with a known but misplaced alias. The single correction returned the same invalid placement and was rejected. It added 1.24 s, 96 input tokens and 17 output tokens. Recovery is evaluation-only.

## Live regression

- Apple first replay. The model sent invalid Search arguments three times and initiated no provider calls. The resulting progress-style answer exposed a separate fail-open path. The code now remembers that research was requested before argument validation, reports only invalid field names, and abstains if the model later offers unsupported text.
- Apple recheck. Search and Extract succeeded. Both evidence items reached Qwen, and the final marker selected the authorized extracted proof. The model also emitted uncited lines including a heading, so the complete answer was rejected. It abstained at 16.4 s, with no truncation and 216 total output tokens.
- US GDP first replay. One Search attempt found evidence. Its final formatting was rejected and the assistant abstained at 12.2 s.
- US GDP recheck. One Search attempt produced a response in 10.8 s with three validated references and 149 total output tokens. The BEA release supports 4.3% in Q3 2026 and 2.2% in Q2. The response omitted that the rates were annualized and included two casing variants of the BEA landing-page URL. The release itself supports both rates. Only one of the retrieved cited excerpts contained both figures, and the answer therefore only partially met the semantic criteria. [Official release](https://www.bea.gov/news/2026/gdp-second-estimate-and-corporate-profits-3rd-quarter-2026)

Four actual Parallel attempts cost an estimated $0.004 at the public Fast Search and single-URL Extract prices. Argument errors initiated no billed requests. No account invoice was consulted. [Parallel pricing](https://docs.parallel.ai/getting-started/pricing)

## Proposed commits

1. **Trusted Sources Registry.** Stage the original source entries in `ai-service/app/data/trusted_sources.json`, `app/services/trusted_sources.py`, `tests/test_trusted_sources.py` and the registry section of the AI README. Exclude the Parallel-specific `web_retrieval` fields until commit 4.
2. **Financial tools and provenance.** Stage `ai-service/app/clients/financial_client.py`, `app/services/financial_provenance.py`, `app/tools/financial_data.py`, `tests/test_financial_tools.py` before citation-specific assertions, and the calculator-test setup updates. On Spring, include `marketdata/FinancialRead.java`, `marketdata/internal/FinancialReadController.java`, `marketdata/internal/FinancialReadGrants.java`, `MarketDataClient.java`, `CachingMarketDataClient.java`, `FmpMarketDataClient.java`, `FmpCompanyMapper.java`, the financial parts of `MarketDataConfiguration.java`, `SecurityConfig.java`, `application.yaml` and `FastApiClient.java`, plus `FinancialReadTest.java`, the internal authorization case in `InstrumentLookupTest.java` and the grant case in `ConversationStreamingTest.java`. Include only financial portions of FastAPI shared files, environment examples and READMEs.
3. **Platform Awareness.** Stage Spring `backend/platform/`, its test package and `platform-registry.json`, migration `V15__add_conversation_platform_metadata.sql`, the platform portions of the conversation DTOs, entities, services and bridge, and the platform reference changes in FastAPI `schemas/chat.py`, `routers/chat.py` and `services/context_service.py`. Include `frontend/src/lib/sapio-platform.ts`, `components/sapio-ai/platform-cards.tsx`, Learn/Ask entry-point changes and the platform portions of the frontend chat helpers and tests. Company context depends on the earlier financial identity API.
4. **Parallel Search and Extract.** Stage `app/tools/web_search.py`, the SDK pin in `requirements.txt`, registry retrieval flags and the Parallel portions of `app/main.py`, `app/core/config.py`, `app/services/chat_service.py`, `app/services/tool_service.py`, `tests/test_parallel_web.py`, the AI README and `.env.example`. Use the previously requested Parallel commit message once dependencies are published.
5. **Citations and stabilization.** Stage `app/services/citations.py`, the citation portions of `app/{core/telemetry,routers/chat,schemas/chat,services/chat_service,services/tool_service}.py`, `tests/test_citations.py`, citation assertions in the tool tests, this report, the fixture dataset and its runner. Include Spring `conversation/dto/CitationMetadata.java`, `V16__add_assistant_citations.sql` and the citation-specific conversation and SSE hunks. Include frontend `citation-sources.tsx`, `sapio-message.tsx` and the citation portions of `sapio-sse.ts`, `sapio-api.ts`, `sapio-state.ts`, `use-sapio-chat.ts` and `sapio.test.mjs`.

Several shared files have mixed hunks in the working tree, notably `main.py`, `chat_service.py`, `tool_service.py`, `FastApiClient.java`, `ConversationStreamingService.java` and the frontend SSE files. Reconstruct each layer in a temporary index or isolated checkout and verify it independently before advancing. Preserve the exploratory root-level Python scripts, the empty `app/tools/init.py`, local environment files and unrelated changes outside this series. No files have been staged.
