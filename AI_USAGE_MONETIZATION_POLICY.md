# Sapio AI Usage & Monetization Policy

| Field | Value |
| --- | --- |
| Version | 1.0 |
| Status | Proposed for Product, Engineering, FinOps and Legal review |
| Scope | All Sapio AI operations, providers, tiers and user-facing surfaces |

Read this policy together with the [AI Reliability Policy](AI_RELIABILITY_POLICY.md).
That policy governs verification, security, abstention and the strict
non-advisory rule. This document governs resource use and commercial design.
The tier matrix, limits, prices and costs below are hypotheses for evaluation.

## 1. Binding principles

Sapio AI MUST measure the resource consumption of every operation, including
methods that do not invoke an LLM. Measurement can use attributable usage such
as tokens, CPU time, requests or bytes. The backend MUST authorize expensive
work before execution and enforce configurable limits. No tier may offer
genuinely unlimited AI usage. Cost reductions MUST preserve verification,
privacy, safety and appropriate abstention. Sapio AI MUST NOT recommend an
investment, regardless of tier or price. Paid plans sell greater research
capability with the same reliability requirements.

Use the current Spring Boot, FastAPI, PostgreSQL and Next.js architecture.
Engineering SHOULD reuse approved providers and existing services. Add a
provider, framework or shared infrastructure only when measurements show a
quality, capacity or cost benefit.

## 2. Proposed plans and limits

| Capability | Free | Pro |
| --- | --- | --- |
| Financial chat | Limited | Extended |
| Financial education | Yes | Yes |
| Financial data | Essential | Advanced |
| Financial calculator | Yes | Yes |
| Verified sources and citations | Yes | Yes |
| Conversation history | Yes | Yes |
| Web research | Limited | Extended |
| Company comparison | Standard | Advanced |
| Conversation context | Standard | Extended when validated |
| Document analysis | Unavailable | Yes |
| Investment thesis review | Basic evidence review | Advanced evidence and risk review |
| Deep Research | Unavailable | Yes |
| Advanced LLM access | Unplanned | Potential, subject to evaluation |
| Investment recommendations | Never | Never |

The table is a capability design, including planned features. Launch
communications MUST distinguish released features from planned ones.
Verified sources and traceable citations are common release requirements
where evidence is used. Pro may add breadth or depth, with the same evidence
standard. Thesis review MUST assess quality of research without endorsing an
asset or trading decision.

| Provisional resource allowance | Free | Pro |
| --- | ---: | ---: |
| AI messages per day | 10 | 100 |
| Web searches per month | 5 | 100 |
| Document analyses per month | 0 | 20 |
| Deep Research workflows per month | 0 | 10 |
| Concurrent generations across all conversations | 1 | 1 |
| Initial model context window | 8,192 tokens | 8,192 tokens |

Advertised quotas are ceilings subject to operational safeguards and capacity.
Define one configurable charging event per usage dimension. Decide reset
timezone, retry eligibility, cancellation treatment and whether workflows
consume the same visible search quota before advertising the limits. An equal
initial context window means extended Pro context must deliver another verified
benefit or wait for a measured context change.

### Internal operations and routing

| Operation | Illustrative internal credits | Future route |
| --- | ---: | --- |
| Financial calculation | Measure execution, weight TBD | Deterministic functions |
| Simple financial data retrieval | Measure calls, weight TBD | Existing Spring financial services and structured response |
| Educational question | 1 | Verified educational content or economical LLM |
| Standard financial analysis | 2 | Verified financial data with LLM interpretation |
| Web research or current news | 5 | Approved Search with verified evidence and LLM synthesis where needed |
| Document analysis | 10 | Bounded document processing, retrieval and LLM |
| Deep Research | 30 | Bounded future workflow such as LangGraph, only when justified, with an evaluated model |

Internal credits are candidate relative weights, subject to cost measurement.
Use one resource ledger measured in native units to derive estimated monetary
costs and, if useful, weights for forecasting. Credits SHOULD NOT become a
second enforcement ledger or a user currency without a demonstrable benefit.
Nested operations MUST contribute once to monetary totals. Retain Qwen3 8B
for development. Select a production model only after comparable quality,
latency, usage and total-cost evidence. Route simple operations without a model
where possible and avoid repeat provider requests where verified cached data
is valid.

## 3. Accounting and enforcement

Spring MUST own a resource operation ID, associated idempotency key and explicit
attempt IDs. Record request ID, internal pseudonymous user ID, entitlement and
tier snapshot, normalized operation, provider/model, timestamp, status, retry
count and latency. Record available input, output, reasoning and cached-token
counts and their source, tool/search counts, document processing units and
cache hits. Missing breakdowns MUST remain unknown. A measured provider count,
an estimate and an actual provider bill are separate facts. Store a price
schedule version and currency with estimates, and attach bill line references
when reconciliation is possible. Meter self-hosted CPU/GPU occupancy separately.
Telemetry MUST exclude conversation, retrieved or document content and
credentials. Limit access, set retention by purpose, and keep audit and
billing retention distinct from short-lived diagnostics.

1. Authenticate and resolve the entitlement in Spring. Validate per-user
   rates, daily/monthly remaining quotas and concurrent operations across
   conversations. Deny unsupported capabilities before dispatch.
2. In a short PostgreSQL transaction acquire the concurrency slot and reserve
   pessimistic resource bounds against the relevant user and global budgets.
   Caller retries MUST replay the same operation or acquire a separately
   permitted attempt. Parallel requests MUST NOT oversubscribe capacity.
3. Delegate only bounded work. Apply output/context token, tool-call, document
   size/pages/processing, retry and workflow time caps in execution, with
   cancel propagation. Global spend controls MUST include outstanding reserves
   and support an emergency stop; reconcile lagging provider invoices rather
   than treating estimated zero as no cost.
4. Settle once per attempt using available consumption, release unused
   reservation and the slot, and retain known charges for failed or canceled
   calls. Cancellation and loss of a response do not imply a provider refund.
   For unknown consumption keep the reservation or a conservative liability
   until reconciliation or authorized expiry. Recover crashed leases without
   silently granting more budget. Retries MUST obey independent count and
   spending caps, with bounded backoff on transient provider failures.
5. On rejection or mid-operation exhaustion, stop further expensive work,
   offer a safe partial result where verified, and communicate the limit and
   reset information when available. MUST NOT bypass the limit or substitute
   unverifiable facts. An LLM MUST NOT grant access, alter a ledger or approve
   additional spend.

## 4. Cache and privacy

| Data | Proposed cache policy |
| --- | --- |
| Stable educational content | Version by reviewed content and policy, invalidate on corrections and recheck periodically. |
| Company profiles | Key by stable instrument ID, source and jurisdiction, with freshness by attribute and source update. |
| Statements and ratios | Key by period, currency, unit, methodology, source and published revision. Invalidate or disclose restatements. |
| Market data | Match source timestamp, market session and expected freshness. Label delayed data and withhold stale quotes when current values are requested. |
| Web research | Cache approved evidence only within freshness and licensing constraints. Include source, retrieval time and scope in the key or provenance. |
| Private documents and embeddings | Scope by owner and authorization, content version and embedding model. Propagate deletion. Never share private content or derivatives between accounts. |

Verify licensing, caching duration, attribution, redistribution rights and
derived-data rights before launch. Short negative or failure caching with
bounded expiry may dampen provider outages. An outage MUST NOT convert an
older cached fact into a current one. Measure hit rates, duplicate requests
and memory pressure before adding distributed caching or Redis.

## 5. Economics and sensitivity

The proposed Pro price is **€14.99/month VAT included**. Target average variable
AI delivery cost is **≤€0.10 per active Free user per month** and **≤€2 per Pro
subscriber per month**. This simplified model puts incremental data, storage
and serving expenses in delivery cost. Payment fees and fixed/shared costs are
reported separately. All figures below are illustrative inputs, not verified
provider prices, legal VAT guidance or a profitability forecast.

| Input | Illustrative assumption |
| --- | --- |
| Pre-tax subscription revenue | €14.99 ÷ 1.20 = €12.4917, using a hypothetical 20% VAT rate |
| Payments | 2.5% of gross plus €0.25 = €0.62475 per successful monthly payment |
| Net revenue after VAT and payments | €11.86692 per paying subscriber, before delivery expenses |
| Ordinary chat inference | 600 input and 365 output tokens, at €0.40 and €1.20 per million respectively, giving €0.000678 per chat |
| Standalone search | €0.010 per search |
| Metered FMP or comparable financial lookup | €0.002 per lookup plus any shared license minimum |
| Document analysis | €0.025 per document, including €0.005 embeddings, €0.015 processing and €0.005 incremental inference |
| Bounded research workflow | €0.120 including its internal search, inference and tool work |
| Incremental storage and serving | Free €0.005/month, Pro €0.020/month |
| Shared monthly operating base | €60 infrastructure and €40 data/license allocation. Both are placeholders. Real capacity, data rights, overages and minimum licenses can change this materially. |

The 600/365 token mix rounds the prior local Non-Thinking evaluation’s
measured 573.62/364.70 averages. A 40-case synthetic baseline is not
representative of actual customer usage.

Standalone chat/search/lookup counts exclude work already priced inside a
document or workflow. The maximum row tests exhausting the public allowances
together over a 30-day month, with provisional lookup caps of 90 and 1,000 per
tier. Workflow subcalls are covered by separate assumed bounded bundles.
Those bounds are planning assumptions, not implemented limits. If embedded
search shares the public quota, the modeled mix is conservative. If workflow
subcalls or document size are unbounded, the maximum scenario has no credible
ceiling. The maximum row retains the average chat token mix and is therefore
a **quota-volume stress**, not an absolute cost ceiling.

| Scenario | Free chat/search/lookup/doc/research | Pro chat/search/lookup/doc/research |
| --- | --- | --- |
| Low | 10 / 0 / 3 / 0 / 0 | 60 / 3 / 20 / 0 / 0 |
| Expected | 50 / 1 / 15 / 0 / 0 | 300 / 20 / 100 / 2 / 1 |
| High | 150 / 4 / 45 / 0 / 0 | 1,200 / 80 / 400 / 12 / 6 |
| Maximum quota volume | 300 / 5 / 90 / 0 / 0 | 3,000 / 100 / 1,000 / 20 / 10 |

For monthly active users `N` and conversion `c`, assume all paying users
are active and a stable mix for one month. Per-account delivery costs are
`F` for Free and `P` for Pro. Contribution before the shared base is
`N × [c × (11.8669167 − P) − (1 − c) × F]`. The table subtracts the €100
shared base. Break-even conversion at size `N` is
`(F + 100/N) / (11.8669167 − P + F)`, when the denominator is positive.
All amounts are EUR and calculations round only on display.

| Scenario | Free delivery / month | Pro delivery / month | Break-even conversion at 100 / 1,000 / 10,000 MAU |
| --- | ---: | ---: | ---: |
| Low | €0.0178 | €0.1307 | 8.66% / 1.00% / 0.24% |
| Expected | €0.0789 | €0.7934 | 9.67% / 1.60% / 0.80% |
| High | €0.2367 | €3.4536 | 14.30% / 3.89% / 2.85% |
| Maximum quota volume | €0.4384 | €6.7540 | 25.91% / 9.70% / 8.08% |

| Monthly active users | Conversion | Low | Expected | High | Maximum quota volume |
| ---: | ---: | ---: | ---: | ---: | ---: |
| 100 | 1% | -90.02 | -96.74 | -115.02 | -138.29 |
| 100 | 3% | -66.52 | -74.43 | -97.72 | -127.19 |
| 100 | 5% | -43.01 | -52.13 | -80.42 | -116.08 |
| 100 | 10% | 15.76 | 3.63 | -37.17 | -88.33 |
| 1,000 | 1% | -0.24 | -67.38 | -250.20 | -482.89 |
| 1,000 | 3% | 234.84 | 155.67 | -77.20 | -371.86 |
| 1,000 | 5% | 469.92 | 378.72 | 95.80 | -260.83 |
| 1,000 | 10% | 1,057.62 | 936.34 | 528.30 | 16.73 |
| 10,000 | 1% | 897.60 | 226.24 | -1,602.00 | -3,928.87 |
| 10,000 | 3% | 3,248.40 | 2,456.72 | 128.01 | -2,818.61 |
| 10,000 | 5% | 5,599.21 | 4,687.21 | 1,858.01 | -1,708.34 |
| 10,000 | 10% | 11,476.22 | 10,263.42 | 6,183.02 | 1,067.32 |

At 1,000 MAU and 3% conversion, expected ex-VAT revenue is €374.75, payment
fees €18.74 and delivery €100.34. Contribution before the shared base is
€255.67 (68.2% of ex-VAT revenue). After the €100 base, the modeled result is
€155.67 (41.5%). At that adoption, high usage yields −€77.20 and full quota
volume yields −€371.86. At 10,000 MAU and 3%, expected usage yields €2,456.72,
with only €128.01 in the high scenario and −€2,818.61 at maximum quota volume.
The working targets hold at the assumed expected mix and fail at the high
mix. At 100 MAU, even 10% conversion barely covers the expected fixed-base case.

**Token-width stress.** With the current 8,192 context, 1,024 output cap and
64-token safety margin, a request can approach 7,104 prompt tokens and 1,024
output tokens. At these example rates, one such chat costs €0.0040704 and
3,000 chats cost €12.21, more than the €11.87 collected per Pro subscriber
after VAT and payments, even before search, data, documents or research.
The advertised daily message allowance therefore needs a token or cost budget
and a global cap. Larger Pro context and longer answers require a fresh stress
test. Local inference avoids per-token invoices but adds fixed hardware and
energy costs, provisioning, GPU contention and service capacity constraints.

Break-even here means contribution covering the modeled shared base.
Overall profitability requires additional costs and risk allowances for
engineering and support, acquisition, churn, discounts, refunds, taxes,
compliance, provider tier jumps and actual licensing or redistribution rights.
Estimate those separately and rerun the model with contract rates, observed
p50/p95/p99 per-tier costs, conversion, retention and measured concurrency.
A positive row at 10,000 MAU does not show that the same shared infrastructure
can serve 10,000 MAU.

## 6. Responsibilities and repository assessment

| Component | Responsibility |
| --- | --- |
| Spring Boot, with PostgreSQL | Authentication, subscription status, entitlements, quotas, authorization, usage accounting, billing integration, reconciliation and global controls. |
| FastAPI | Cost-aware execution routing, LLM and tool execution under granted bounds, context, provider/native usage measurement and reporting. Spring owns the financial authorization decision. |
| Next.js | Display authorized capabilities, visible limits, quota exhaustion and subscription state. Browser state MUST NOT grant access. |

These are roles within existing services. Prefer PostgreSQL for atomic
reservations and settlement. Preserve the completion/error and replay
semantics of the existing SSE paths. A separate service or Redis has no
initial justification.

| Requirement | Status and reusable evidence | Missing control and risk | Priority, dependency and acceptance |
| --- | --- | --- | --- |
| Identity and ownership | Implemented for conversations. [SecurityConfig](backend/src/main/java/com/quantora/backend/config/SecurityConfig.java) and the [conversation controller](backend/src/main/java/com/quantora/backend/conversation/controller/ConversationController.java) enforce authenticated owner context. | FastAPI is an internal execution service. A directly accessible route could bypass Spring authorization. | P0 before beta. Prove unauthorized requests and cross-user attempts fail before generation. Restrict direct public FastAPI access. |
| Submission replay and streaming lifecycle | Partially implemented. [GenerationTransactions](backend/src/main/java/com/quantora/backend/conversation/service/GenerationTransactions.java), [V12](backend/src/main/resources/db/migration/V12__add_conversation_submissions.sql) and [stream relay](backend/src/main/java/com/quantora/backend/conversation/service/ConversationStreamingService.java) provide idempotency, leases, replay and attempt lifecycle. | Conversation-scoped exclusion does not implement a user-wide generation slot or paid-attempt settlement. | P0 after accounting IDs. Test duplicate replay, simultaneous sends across two conversations, cancel, expiry and recovery without double settlement or quota release. |
| Resource bounds and abuse | Partially implemented. [Auth rate limiter](backend/src/main/java/com/quantora/backend/security/ratelimit/AuthRateLimitFilter.java), [Python config](ai-service/app/core/config.py), [context service](ai-service/app/services/context_service.py) and [chat routes](ai-service/app/routers/chat.py) bound some traffic, prompt size, output and streaming. | Auth endpoint throttling is not AI throttling. No quota, per-user reservation, or aggregate spend cap. | P0 before beta, requires atomic ledger and agreed retry/quota semantics. Race-test reservations and emergency stop across concurrent upstream calls. |
| Telemetry and accounting | Partially implemented. [FastAPI telemetry](ai-service/app/core/telemetry.py) and [Spring client](backend/src/main/java/com/quantora/backend/conversation/client/FastApiClient.java) correlate requests and record latency, token estimate/provider counts and outcomes. | No durable metering ledger, tier snapshot, cost schedule or invoice reconciliation. Cancel and provider failures may lack final usage. | P0 before model selection for shadow metering, before beta for reservation. Match attempt IDs end to end; unknown or late usage must not settle as zero. |
| Financial retrieval and cache | Partially implemented. [MarketDataConfiguration](backend/src/main/java/com/quantora/backend/config/MarketDataConfiguration.java) and [CachingMarketDataClient](backend/src/main/java/com/quantora/backend/marketdata/CachingMarketDataClient.java) provide FMP integration and in-process public market-data caching for Spring features. | Chat has no approved financial tool path. Shared TTL does not establish per-data freshness, rights or economics. | P1, requires approved sources and licensing. Test that permitted cached data reduces calls, expired data is identified and no private account content is shared. |
| Cost-aware routing | Not implemented in chat. The [chat service](ai-service/app/services/chat_service.py) invokes Qwen3. Spring financial services can support explicit deterministic and data paths. | Simple queries cost inference; future multi-step work could multiply calls. | P1 after measurement and verified data/calculator interfaces. Prove matched routes bypass the model where valid and unreliable requests abstain. |
| Model evaluation and policy parity | Partially implemented. [Evaluation runner](ai-service/app/evaluations/runner.py) and [paired comparison](ai-service/app/evaluations/thinking.py) provide quality and latency evidence. | Local token counts are not commercial bills or capacity measures. Baseline coverage does not demonstrate strict non-advisory enforcement or identical tier behavior. | P0 before provider/model choice. Measure comparable quality, total cost, peak capacity and repeated runs. Test all critical reliability controls across tiers before release. |
| Entitlements, billing and quota UI | Not implemented. [Next.js API client](frontend/src/lib/sapio-api.ts) parses the existing conversation transport, including streamed errors. | No tier, subscription lifecycle, billing events, usage indicators or entitlement synchronization. | P0 commercial launch, depends on beta ledger, confirmed rights and approved product design. Test signed and replayed billing events, renewals, failures, cancellation, downgrade and consistent UI. |

## 7. Minimal implementation roadmap

1. **Current AI development.** Use bounded work and explicit execution
   outcomes for each new capability. Preserve correlation IDs, no-content
   telemetry and the common reliability gates. Require a resource unit and
   worst-case execution envelope in each design. Run deterministic and
   non-advisory regressions before enabling it.
2. **Before production model selection.** Add a Spring-owned shadow usage
   record linked to FastAPI usage by request and attempt ID. Capture input,
   output, cancellation, retries and available provider totals plus
   model/provider tags. Track costs with configurable hypothetical rates,
   separate observed and unknown units, and benchmark concurrency and peak
   workloads alongside quality. Acceptance includes replay without duplicate
   accounting, empty/canceled trace coverage and no message content.
3. **Before public beta.** Use the shadow ledger evidence to choose
   configurable limits. Enforce per-account slot, atomic reservations,
   settlement, tool and workflow caps, rate limits and an emergency global
   stop. Restrict the FastAPI deployment boundary. Prove race safety,
   outages, cancellation and graceful exhaustion end to end. Roll out within
   an explicit operator budget, with verified-data and safety gates in place.
4. **Before commercial launch.** Validate legal scope and distribution rights.
   Approve tiers, pricing, VAT handling, entitlements and lifecycle rules.
   Build billing integration only once the beta controls work. Verify
   idempotent and signed billing events, entitlement transitions,
   reconciliation, reliable refunds and clear Next.js usage states.
5. **After measuring actual usage.** Revisit context expansion, routing
   between models, specialized cache layers and bounded Deep Research.
   Require a measurable savings or capacity benefit without weakening the
   reliability gates. Avoid additional providers or infrastructure when the
   measured problem can be solved through smaller improvements.

## 8. Open decisions and main risks

- Confirm which operation consumes each visible quota, whether nested
  searches debit the same allowance and what events count on timeout,
  cancellation and retry. Choose the reset timezone and treatment of expired
  sessions and subscription transitions.
- Treat the proposed quotas and price as unvalidated. Choose an acceptable
  p95/p99 spend per account, share of maximum usage, beta reserve and
  acceptable behavior when global capacity is reached.
- Confirm paid plan capabilities that are valuable independently of message
  count. At launch, equal 8,192-token context settings do not support
  advertising a larger Pro model window. Further research depth can be
  described only when the feature exists.
- Establish actual payment terms, VAT jurisdictions, attribution,
  licensing and redistribution rights. A working FMP integration does
  not establish rights for a fee-supported or redistributed product.
- Decide approved metering retention, privacy review, operations ownership,
  observability access and acceptable invoice reconciliation lag. Do not
  add a user-facing credit system based solely on provisional internal weights.

**Recommended next technical task** · Design and validate shadow usage
accounting through the existing Spring-to-FastAPI correlation path. Start with
successful, canceled and retried chat attempts, enforce one record per attempt,
and compare estimated cost with independently measured model consumption.
Use that evidence to pick beta budgets and assess suitable production models.
