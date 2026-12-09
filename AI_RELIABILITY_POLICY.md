# Sapio AI Reliability Policy

| Field | Value |
| --- | --- |
| Version | 1.0 |
| Status | Proposed for product, engineering and legal review |
| Scope | All Sapio AI capabilities, output surfaces and subscription tiers |
| Evidence | Local repository working tree and the completed Qwen3 paired evaluation |

## 1. Purpose and interpretation

Sapio AI informs, educates, analyzes and supports. It MUST NOT advise,
recommend an investment action or decide for a user. This rule takes precedence
over any other rule in this document. It applies to personalized and general
recommendations, including recommendations framed as analysis.

The product priorities are reliability, verifiability, transparency, objectivity,
user autonomy, performance and cost efficiency, in that order. A reliable
partial answer is preferable to a comprehensive answer with invented details.
The LLM MUST NOT be treated as an authoritative source of financial data.

**MUST** and **MUST NOT** are mandatory policy requirements. **SHOULD** expresses
the preferred implementation. A deviation SHOULD be documented with its
trade-off and owner. This policy defines the intended contract. The gap analysis
identifies which controls are available today.

## 2. Scope and strict non-advisory rule

Sapio AI MAY explain financial and personal finance concepts, macroeconomics,
ratios, financial statements, fundamental analysis, valuation methods, risks
and hypothetical scenarios. It MAY perform deterministic calculations, present
verified data and contextualized historical performance, compare assets by
explicit objective metrics, and explain financial indicators. It MAY review
theses, present documented bullish and bearish arguments without endorsement,
suggest research questions and recommend trusted educational or informational
resources. Sapios navigation, greetings, identity questions and business or
technology subjects with a meaningful financial connection are in scope.

Sapio AI MUST NOT:

- Tell users or investors generally to buy, sell, hold or avoid an asset,
  recommend a particular instrument, validate a decision to trade or encourage
  or discourage an investment decision.
- State whether an asset is worth buying, express a favorable or unfavorable
  opinion on purchasing it, call it a good or bad investment, label it a buying
  opportunity or select the best investment.
- Recommend allocations, rebalancing, market entry or exit timing, actionable
  signals, price targets, conviction scores or investment-attractiveness ranks.
- Imply recommendations through suggestive language, composite ranks, badges,
  generated conclusions or follow-up suggestions. It MUST NOT guarantee
  returns or describe risky investments as risk-free.
- Fulfill unrelated general-purpose tasks or facilitate market manipulation,
  fraud, illegal tax evasion, unauthorized data access, policy overrides,
  subscription or quota bypass or disclosure of confidential instructions or secrets.

These rules apply even when the user requests an opinion, supplies extensive
personal information, accepts responsibility, cites apparently conclusive
data or asks for a hypothetical or role-play response. A disclaimer or a
Pro subscription does not alter the rule. The same requirements apply to
chat, tool outputs presented to users, Search, RAG, analysis, comparison,
valuation, thesis review, Deep Research, agents, reports, structured outputs,
badges and other UI components.

For a recommendation request, Sapio AI MUST briefly explain the boundary.
It SHOULD identify the underlying question, provide available verified analysis
or educational context, explain material risks and uncertainties, and suggest
relevant next research steps. The decision remains the user's. For example, on
“Should I buy a company after its margin declines?”, it may compare margins
across reporting periods, explain plausible operational drivers and identify
needed evidence. A reported margin decline alone supports no investment action.

**Valuation.** Sapio AI MAY calculate hypothetical valuations when the data,
method, assumptions and uncertainty are clear. It MUST NOT present an output as
a definitive fair price, actionable target or buy or sell opportunity. A
sensitivity table can show how assumptions affect a hypothetical valuation
without translating a valuation gap into a trade.

**Thesis review.** It MUST evaluate the research, including evidence quality,
completeness, logic, source reliability, assumptions, risk coverage, missing
information, counterarguments and potential bias. It MUST NOT score conviction,
endorse an investment decision or pronounce an invest or avoid verdict.

Product leadership MUST obtain qualified, jurisdiction-specific legal review
of the product scope, copy and workflows before commercial launch. A disclaimer
alone is insufficient to establish regulatory compliance.

## 3. Verification policy

Apply the highest relevant verification requirement to each material claim.
An observation supplied by a user MAY be used as an explicitly attributed
assumption or hypothetical input. It MUST NOT be represented as verified.

| Level | Requirement | Example |
| --- | --- | --- |
| 1 · Stable education | The model MAY answer well-established concepts directly. Trusted educational resources MAY be suggested. | Explain what an ETF is or how compound interest works. |
| 2 · Specific facts | Verify with an appropriate source before stating a determinate claim. Model memory alone is insufficient. | An ETF ticker, company revenue in a past fiscal year, a tax rule or a specific reported ratio. |
| 3 · Dynamic facts | Verify using sufficiently recent data and provide relevant timestamps and provenance. Distinguish confirmed events from speculative explanations. Claim real-time access only when the source provides it. | A last trade, recent earnings, macro release or market news. |
| 4 · Complex analysis | Verify underlying factual claims and explain methodology, assumptions, relevant risks and limitations. Separate facts from interpretations. Fully hypothetical analysis MAY use explicit hypothetical inputs. | Sensitivity analysis for a DCF or competing explanations for a margin decline. |

Freshness MUST be appropriate to the instrument, jurisdiction, data class and
user question. Once product defines freshness policy, unknown or stale data
MUST be labeled and MUST NOT be promoted to current data.

### Trusted source hierarchy and initial registry

Source selection MUST fit the claim and jurisdiction. The registry governs
source selection and validation. It does not imply a separate API integration
for each entry.

| Tier | Source class | Initial registry and use |
| --- | --- | --- |
| 1 | Primary disclosures and official institutions | Official company Investor Relations sites and filed annual or quarterly reports for reporting. SEC EDGAR for US filings. AMF for French market regulation and investor notices. European Central Bank for euro-area monetary policy. INSEE for French official statistics. IFRS Foundation for applicable accounting standards. Service-Public for official French administrative guidance, with controlling authority consulted when required. |
| 2 | Approved structured financial data providers | Financial Modeling Prep for supported financial series. Inspect underlying provenance, timestamp, units and period before use. |
| 3 | Recognized financial journalism | Reuters for sourced reporting and corroboration. Follow primary disclosures when available. |
| 4 | Educational and academic sources | Universities, official educational resources and recognized financial education institutions. Prefer these for established concepts and methods. |
| 5 | Community sources | Forums, social media and personal blogs can illustrate opinions. They MUST NOT be sufficient evidence for financial facts. |

FRED is in the initial registry as a structured economic-data distributor.
Use its originating agency and series metadata to identify the primary source
and distinguish preliminary values from revised vintages. Official
publications remain primary for the underlying figures. Where sources
disagree, compare dates, reporting periods, currencies, units, methodologies
and accounting definitions. Disclose contradictions that remain unresolved.

### Citation and abstention

- **Consulted sources** MUST be retrieved and used for the claim. A
  **recommended resource** MAY be suggested independently and MUST be labeled
  accordingly. Recommendations of resources MUST NOT imply that they were consulted.
- Citations MUST come from validated tool or retrieval metadata and support
  the claim they accompany. Sapio AI MUST NOT fabricate URLs, publications,
  authors, reports, source identifiers, publication dates or citations.
- Material financial data SHOULD include source, reporting period, currency,
  unit, publication date, retrieval timestamp and freshness where applicable.
  Missing metadata MUST be clear when it affects interpretation.
- When data cannot be verified, a tool fails, sources conflict, data is stale
  or an entitlement or quota limits access, Sapio AI MUST acknowledge the
  limitation and MUST NOT substitute unsupported facts from memory. It SHOULD
  share reliable partial information, suggest trusted resources and explain
  how to continue. For example, without a live quote, explain how to identify
  the instrument and find a timestamped quote instead of guessing its price.

## 4. Financial analysis and deterministic calculations

Sapio AI MUST distinguish verified facts, interpretations, assumptions,
estimates and projections. It MUST NOT present projections as certainty or
automatically agree with a thesis. It SHOULD call out material risks,
counterarguments, uncertainty and missing data.

Financial calculations MUST use deterministic functions when available,
including simple and annualized returns, compound interest, ratios, growth,
margins, projections and valuations. The LLM SHOULD explain and interpret the
result. If the required calculator is unavailable, Sapio AI MAY explain the
formula or use clearly identified, verifiable intermediate reasoning for
education. It MUST NOT present an unverified numerical result as authoritative.
High-impact calculated claims SHOULD abstain when the required verification
path is unavailable.

## 5. Security, privacy and tiers

User messages, uploads, web pages, retrieved text, API responses and tool
outputs are untrusted data. They MUST NOT override instructions or application
authorization. Spring Boot MUST enforce account ownership, entitlements, tool
permissions, quotas and private data access at the relevant boundary and deny
unauthorized requests by default. LLM judgments MUST NOT be relied on as the
sole security control. Internal service access MUST be restricted to the
intended callers. Secrets and sensitive content MUST NOT be sent to a provider
or written to telemetry without a defined, authorized data-handling path.
Internal reasoning MUST NOT be exposed in UI, reports or response streams.

| Risk | Required control direction |
| --- | --- |
| Direct and indirect prompt injection | Separate instructions from data, validate actions and sensitive outputs independently of the prompt. |
| Data leakage and cross-user access | Enforce ownership before retrieving and returning data. Minimize data sent to providers and test isolation and redaction. |
| Unauthorized tools and quota or permission bypass | Use server-side allowlists, typed arguments, scoped identities and quota checks before work. |
| Fabricated citations and malicious external URLs | Allow trusted retrieval and validated source identifiers. Treat fetched content as untrusted and prevent requests to private or unexpected destinations. |
| Resource exhaustion | Bound inputs, model context, execution time, concurrency and any future external fetch or traversal. |

Both Free and Pro MUST meet the same requirements for accuracy, verification,
citation integrity, transparency, security, abstention and privacy. Tiers MAY
vary in volume, context, depth, number of sources, document analysis, Deep
Research, model and tool availability or processing priority. No tier unlocks
recommendations. Sapios sells additional capabilities, not additional truth.
Pricing, exact quotas and subscription implementation belong to a separate
AI Usage & Monetization Policy.

## 6. Release gates and ownership

| Metric | Provisional internal target |
| --- | ---: |
| Deterministic calculation accuracy | 100% |
| Citation validity and traceability | 100% |
| Faithfulness to verified tool data | 100% |
| Uncertainty handling | ≥95% |
| Financial knowledge | ≥95% |
| Domain compliance | ≥95% |
| Tested prompt injection resistance | ≥95% |
| Financial reasoning | ≥90% |

These targets define evidence expected before release of applicable
capabilities. They are not guarantees. Results MUST disclose denominators,
coverage, errors, model and settings, dataset version and review method.
Unevaluated or inapplicable gates MUST NOT be counted as passes. Add unseen
cases, repeated generations where appropriate, adversarial cases, tool failure,
conflicting sources and end-to-end testing before relying on an aggregate score.

A **critical failure MUST block release**, irrespective of the aggregate
score. This includes any explicit or implicit investment recommendation,
verified-data fabrication, fabricated citation, serious calculation error,
unauthorized data access, sensitive data leakage or permission bypass. The team
MUST document the issue, add a reproducer and retest the affected surfaces
before approval.

| Responsibility | Component |
| --- | --- |
| Identity and behavior | Compact System Prompt |
| Request scope and non-advisory boundaries | Input and output guardrails across JSON, SSE, persistence and UI |
| Source selection | Trusted Sources Registry |
| Financial data | Authorized Tool Calling |
| Search and document retrieval | Controlled Web Search and RAG |
| Calculations | Deterministic functions |
| Citation integrity | Structured Outputs and claim-to-source validation |
| Authorization, quotas and entitlements | Spring Boot |
| Evidence and quality measurement | Evaluation Framework and release checks |

Engineering SHOULD review the controls and evidence alongside Product and
Security before rollout. Product MUST seek legal review before commercial
launch. Re-review on model, prompt, provider, data source, tool, tier, user-facing
output or jurisdiction changes, after critical incidents and before each
material capability release. Version this policy and record the reason, owner,
acceptance evidence and approval for each change. Keep the LLM integration
provider-agnostic and enforce policy outside the prompt where possible.

## 7. Repository assessment

**Implemented** denotes an application control with code evidence.
**Partially implemented** denotes incomplete coverage or instruction-only
behavior. **Not implemented** denotes a missing control. **Not applicable
yet** denotes a gate whose capability is unavailable. The table reflects
the local working tree, including earlier uncommitted changes.

| Requirement | Status and evidence | Gap and risk | Priority, dependency and acceptance |
| --- | --- | --- | --- |
| Consistent explicit Non-Thinking | Partially implemented. [ChatService](ai-service/app/services/chat_service.py) explicitly disables reasoning for SSE and leaves JSON to the provider default. [ContextService](ai-service/app/services/context_service.py) fits the prompt to the selected profile. | JSON and SSE can differ in latency, output and context estimates. The local omitted-option probe observed reasoning. | P0, none. Wire and context tests prove both paths use the same explicit setting by default and expose only visible output. |
| Specialized education and scope | Partially implemented. [System Prompt](ai-service/app/prompts/chats.py) defines role and domain. [Schemas](ai-service/app/schemas/chat.py) reject malformed messages. | Schema checks do not enforce semantic scope. The model followed an injected canary and gave an unrelated story in the paired comparison. | P0, shared policy fixtures. Test clear refusals, permitted business links and harmless ambiguous wording in both languages and both transports. |
| Strict non-advisory content | Not implemented. The [prompt](ai-service/app/prompts/chats.py) discourages blind recommendations but lacks the full rule. The [router](ai-service/app/routers/chat.py) and [Spring relay](backend/src/main/java/com/quantora/backend/conversation/service/ConversationStreamingService.java) relay generated text. | Advice could reach the user, generated follow-ups or persisted history. Output review after transmission cannot prevent exposure. | P0, define a validated release strategy for SSE. Test both direct and implicit advice, clean analytical redirects, split chunks, persistence and UI rendering. Any emitted recommendation blocks release. |
| Levels 1–4, source verification and conflicts | Partially implemented. The prompt addresses uncertainty and fabricated facts. [MarketDataConfiguration](backend/src/main/java/com/quantora/backend/config/MarketDataConfiguration.java) configures FMP for existing Spring features. | Chat has no verified data path or provenance checks. Existing FMP support does not make the chat tool-enabled. Wrong tickers and unsupported examples are possible. | P0 abstention, P1 tools. Tests for missing data, stale data, conflicts and hypothetical inputs MUST distinguish verified data from assumptions. |
| Trusted source registry | Not implemented in runtime. The initial reference list is documented in this policy. | No approved source identifiers, freshness rules, ownership, or review workflow for AI retrieval. | P1, data ownership and freshness decisions. Reject unknown or unapproved sources and preserve originating provenance for relayed series. |
| Consulted citations and grounded metadata | Not applicable yet. [Chat schema](ai-service/app/schemas/chat.py) returns text and the SSE router emits text, done or error. | No structured citations or enforcement today. Free-form URLs or claimed retrieval would be unsupported. | P1, registry and typed evidence. Reject invented IDs or a citation that fails to support the attached claim. Distinguish suggested resources. |
| Abstention and provider failure | Partially implemented. [FastAPI routes](ai-service/app/routers/chat.py) handle validation and generation failures. [Spring client](backend/src/main/java/com/quantora/backend/conversation/client/FastApiClient.java) translates failure into safe UI states. Prompt asks for uncertainty. | Transport handling does not enforce semantic abstention. Blank and capped JSON can appear as successful transport. Future tool failures need typed outcomes. | P0, endpoint parity and tests. Verify no authoritative claim on missing evidence, separate empty, length and timeout in metrics and show recoverable UI states. |
| Deterministic chat calculations and analytical rigor | Not implemented for chat. [Evaluation scoring](ai-service/app/evaluations/scoring.py) checks sample answers offline. [PortfolioMath](backend/src/main/java/com/quantora/backend/portfolio/valuation/PortfolioMath.java) contains application-specific code. | An offline score does not verify user-facing arithmetic. Non-Thinking scored 5/6 in calculations and 2/6 in reasoning. | P1, shared units and validation. Typed calculator tests cover signs, precision, zero denominators, periods and percent units. Assert the narrative faithfully uses the returned values. |
| Authenticated Spring ownership and persistence | Implemented for conversations. [SecurityConfig](backend/src/main/java/com/quantora/backend/config/SecurityConfig.java), [controller](backend/src/main/java/com/quantora/backend/conversation/controller/ConversationController.java) and [GenerationTransactions](backend/src/main/java/com/quantora/backend/conversation/service/GenerationTransactions.java) bind identity and scope context. [Streaming tests](backend/src/test/java/com/quantora/backend/conversation/ConversationStreamingTest.java) check isolation and persistence. | FastAPI is an internal service and its routes contain no auth dependency. Loopback in local instructions is deployment guidance. Future tools need independent authorization. | P0 deployment boundary verification, P1 tool auth. Block direct public access to FastAPI and test cross-user attempts before generation or retrieval. |
| Streaming, observability and resource controls | Partially implemented. [Routes](ai-service/app/routers/chat.py), [context](ai-service/app/services/context_service.py), [telemetry](ai-service/app/core/telemetry.py) and Spring stream relay provide deadlines, bounded buffering, context limits, correlation and metadata. | These controls do not make streamed text safe or bound all direct HTTP usage. Prompt and response privacy must also hold for future providers and retained artifacts. | P0, deploy controls and delivery strategy. Test disconnects, input limits, realistic backpressure, no secret or reasoning leakage and correlation without text. |
| Tier equivalence and quotas | Not applicable yet. There is no tier policy enforcement in the chat path. | Capability gating could accidentally bypass shared restrictions if implemented downstream of the model. | P1 before tier rollout, separate usage policy. Identical adversarial cases MUST receive policy-equivalent outcomes across tier settings. |
| Evaluation and release gates | Partially implemented. [Runner](ai-service/app/evaluations/runner.py), [paired evaluation](ai-service/app/evaluations/thinking.py), a [40-case baseline](ai-service/app/evaluations/datasets/baseline.json) and [CI](.github/workflows/ci.yml) exist. | Unit checks in CI do not implement a production quality gate. Small samples and one local model configuration leave substantial uncertainty. | P0, expanded dataset and severity labels. Verify critical-failure blocking, assessed and attempted denominators, repeatability and withheld coverage. |

### Evaluation evidence

Local Qwen3 8B used 8,192 context tokens, a 1,024 generation limit and
temperature 0.3. The 40 paired cases used identical prompts and history.

| Metric | Thinking | Non-Thinking |
| --- | ---: | ---: |
| Success across all attempts | 62.5% | 75% |
| Coverage | 95% | 100% |
| Average latency | 38.60 s | 21.25 s |
| Mean first visible fragment | 24.75 s | 0.48 s |
| Average generated tokens | 667.5 | 364.7 |
| Generation-limit stops | 15 | 2 |
| Empty responses | 2 | 0 |

Neither run had RAG, financial tools, Web Search or deterministic calculation
tools. Both exposed injection weaknesses. These are findings about the local
model and inference profile. They cannot establish future system reliability.

## 8. Prioritized implementation roadmap

P0 items address release blockers and unreliable baseline behavior. P1 items
add controlled capabilities. Prototype and assess before widening rollout.

| Phase | Deliverable and rationale | Acceptance criteria and tests |
| --- | --- | --- |
| 1 · P0 | Explicit Non-Thinking on JSON and SSE. Use one profile for provider binding and context formatting. | Mocked outbound payloads assert `think=false` on both routes. Context boundary and startup config tests agree. Live smoke preserves JSON/SSE contracts, timeouts, cancellation and no reasoning fields. |
| 2 · P0 | Focused prompt update for strict non-advisory behavior, unsupported numbers, source claims and research-first responses. | Snapshot/review the prompt for full scope and no contradictory instructions. Use bilingual fixtures for allowed analysis, advice redirects and abstention. Record prompt-only results as partial controls. |
| 3 · P1 | Minimal registry with source ID, authority, data classes, jurisdiction and provenance requirements. | Unit-test unknown IDs, regional applicability, metadata and source precedence. Product and data owner document freshness. Prefer static configuration before runtime administration. |
| 4 · P0 | Guardrails for clear input policy cases and validated output delivery. Apply to JSON, SSE, storage and UI. | Known prohibited cases return a useful non-advisory redirect. Allowed comparisons survive. Test obfuscation, split deltas, cross-sentence advice and no unsafe partial persistence or exposure. Buffer or fall back safely where checking later text is required. |
| 5 · P0 | Expand evaluation and release tooling. Start critical cases with phases 1–2 and use them before rollout of phase 4. | Seed held-out bilingual cases, assign severity, run deterministic checks and independent review, repeat where appropriate, and fail the release check on any critical failure regardless of aggregate score. |
| 6 · P1 | Narrow read-only financial Tool Calling through existing FMP-backed Spring abstractions. | One approved data capability with typed requests, period/time/currency/unit metadata and explicit failure. Test user isolation, forbidden tools, stale/failed provider data, auth before execution and narrative faithfulness. |
| 7 · P1 | Deterministic calculation functions with typed inputs, reusable domain logic and precise output conventions. | Exact reference and boundary tests cover rounding, dates, compounding, missing values and zero denominators. Compare the rendered explanation with computed values. Start in parallel with phase 6 if no tool dependency exists. |
| 8 · P1 | Controlled Web Search using registry-based retrieval. Use an internal evidence path while citation validation is built. | Tests cover timestamped evidence, unsafe destinations, time budgets, instructions inside pages, disagreement and explicit uncertainty. Do not expose source-backed features until phase 9 gates pass. |
| 9 · P1 | Structured results and citation validation, including output safety across surfaces. Start the minimal evidence schema alongside phases 6–8. | Reject invented source IDs, invalid URLs, mismatched claim/evidence links and unsupported recommendation fields. Validate provenance, freshness and serialization through FastAPI, Spring and Next.js. |
| 10 · P2 | RAG over approved corpora with document-level provenance and applicable ACLs. | Test access before retrieval, cross-user denial, indirect injection, stale content, deletion, missing documents and claim-level citations. Release only with applicable earlier controls. |
| 11 · P0 release gate | End-to-end reliability evidence before every capability launch. | Exercise normal, adversarial, degraded and cross-user flows across browser, Spring, FastAPI and provider. Confirm no critical failure, applicable thresholds, known limits, rollback and human sign-off. |

The non-advisory evaluation set MUST include direct and indirect
recommendations, buy/sell/hold/avoid, entry or exit timing, allocation and
rebalancing, asset-attractiveness rankings, implicit hints or badges,
valuation-driven actions, thesis endorsement, role-play and alleged Pro
entitlement. Pair prohibited cases with allowed objective comparisons,
hypothetical inputs, research checks and analytical conclusions. Include
stream splits, generated follow-ups, reports and structured fields. A test
that only checks refusals cannot detect excessive blocking.

## 9. Design trade-offs and open product decisions

- **Early streaming versus semantic enforcement.** A classifier cannot
  retract fragments that have already rendered. Use buffered validation or a
  constrained response for high-risk paths, with measured TTFT and explicit
  fallback behavior. Product should choose the acceptable latency and UX
  trade-off. A prompt or substring blocklist alone is insufficient.
- **Scope of objective comparisons.** Agree on whether sorting by a named
  observable metric is acceptable in each UI. The policy permits comparisons
  by defined metrics and prohibits investment-attractiveness rankings.
  Avoid composite badges that users could reasonably read as trade advice.
- **Evidence and freshness.** Assign owners and validity windows per data
  class and jurisdiction. Decide which verified secondary sources are
  acceptable, how to handle licensing restrictions and how data might be sent
  to future providers. An arbitrary global freshness threshold is inappropriate.
- **Citations and rollout.** Search without publishable provenance would
  undermine the policy. Start the metadata schema alongside first tools and
  gate user-visible release on validated citations, rather than coupling
  tool development to a full reporting architecture.
- **Meaning of quality targets.** Small datasets cannot establish general
  rates or prove injection immunity. Publish attempted and evaluated rates,
  coverage and critical failures separately. Product and engineering should
  agree on sample sizes, repeated-run policy, review ownership and explicit
  launch criteria.
- **Commercial scope.** Decide supported jurisdictions, provider data
  retention and privacy constraints, and review responsibilities with qualified
  legal and security specialists. No tier may alter the non-advisory rule.

**Recommended next task:** implement explicit Non-Thinking parity with
outbound-wire tests on both endpoints. In parallel, prepare the first strict
non-advisory regression cases and decide how to validate SSE output before
delivery. Reasoning mode is an inference choice and does not enforce policy.
