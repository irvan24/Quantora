# Sapio handoff — 22 December 2026

This is the snapshot for the next assistant, especially for finishing Sapio AI.
Do not treat this file as a license to implement RAG, chunking, embeddings, or
new architecture unless the human asks. Historical notes below remain valid.

## Pre-beta corrections — 23 December 2026

Nine audit items were closed in the working tree. Nothing was committed.

- FMP company pages keep only an exact, unambiguous issuer. Dividend yield stays in percentage points. Overview separates FY figures from TTM ratios. Total debt is never net debt. Daily change uses the previous close. Incomplete totals stay empty.
- Spring `/internal/**` and FastAPI chat/research fail closed on the existing service keys and grants. `SAPIO_CHAT_SERVICE_KEY` is required even on loopback.
- Production refuses `MAIL_PROVIDER=stub`, a missing Resend key, and `onboarding@resend.dev`.
- Account deletion anonymizes the user row, purges Learn, deletes session and mail tokens, and blocks login. The original email can be registered again. Deep Research checkpoints are still outside that purge if the flag is later enabled.

Details, tests, and remaining limits are in `AUDIT_PRE_BETA.md` section 10. Restart Spring and FastAPI before trusting a local company page or deletion against the running processes. Do not commit unless asked.

## Git and working tree

- Single repository: `https://github.com/irvan24/Quantora.git`
- Active branch: `feature/learn`, tracking `origin/feature/learn`
- Last already-pushed commit before this save: `480a209` `[FIX]: (research) finalize research navigation and financial data consistency`
- No nested git repositories
- Other local branches (`main`, `feature/sapio-ai`, `feature/investor-onboarding`) match origin. `feature/frontend-init` is one historical commit ahead of its remote; that commit is already an ancestor of `feature/learn` and is not current work.

## What is implemented (uncommitted until this save)

### Content Studio Learn beta

- 34-unit beta path across Foundations, Financial Analysis, Valuation, and Investment Research, plus 17 supplemental routes.
- New draft units: EPS and share dilution, monetary policy and interest rates, what is fundamental analysis.
- Nova Technologies teaching case, research and valuation dossiers, global validation, visual production inventory, and the beta approval/integration checklist.
- All Studio lessons remain **draft**. Production Learn and the Sapio AI corpus still require human approval and explicit release. Local preview uses `LEARN_DRAFT_PREVIEW=true`.

### Learn product (Studio path)

- `/learn` is the Studio catalog: BoardUI Accordion and Progress Bar adapted to Sapio tokens, chapter progress, Continue/Start Learning, supplemental search.
- Spring `PlatformLearnCatalog` / `PlatformRouter` expose Learn cards to Sapio AI (`learn:` resource IDs). Draft cards stay off public capabilities.
- Studio reader strips learner chrome that should not appear in the article: `## What you'll learn`, `[C#]` claim tags, duplicate `## Sources` when the same URLs already sit in the reviewed source list, and the leading H1. Duration / “Editorial preview” labels were removed from the Studio reader chrome.
- Progress is the signed-in Spring Learn API (`PUT /api/learn/progress`). Opening a lesson writes position `0`, which currently counts as started.

### Workspace UI

- Home dashboard: plan summary, thesis health, research workspace card, dashboard watchlist, licensed market snapshot (empty unless `FMP_MARKET_SNAPSHOT_DISPLAY_LICENSED=true`).
- Plan view restyled with donut allocation. Settings V1 (profile, password, appearance including System, account deletion).
- Shell, sidebar, header, tokens (`globals.css`), and company/journal/watchlist/theses surfaces aligned with the same visual language.
- `GET /api/market/snapshot` is authenticated. Missing vendor data stays empty; the flag does not invent prices.

### Sapio AI (the unfinished product surface)

- Chat generation moved from local Ollama to **Amazon Bedrock** via `langchain_aws.ChatBedrockConverse`. Default model `eu.amazon.nova-lite-v1:0`, region `eu-west-3`. Local SSO uses `BEDROCK_AWS_PROFILE=sapio-dev`; production must use an IAM role and leave the profile empty.
- FastAPI still owns `/chat` and `/chat/stream`. Spring still owns conversations, JWT, grants, and the private FastAPI client.
- Deterministic **language** (`chat_language.py`) and **style** (`chat_style.py`) cues (length, beginner, formality, metric families) sit next to evidence routing.
- **Learn tools**: `search_learn` and `show_learn_resources` call Spring’s private financial/platform API. Cards are the only allowed course titles/links.
- SSE **activity stages** persist on `conversation_messages.activity_stages` (Flyway **V26**). The workspace renders them in `agent-thinking.tsx`.
- RAG V1, hybrid retrieval, optional reranking, Deep Research V1, SEC financial tools, calculators, and Parallel web search are already on `feature/learn` from earlier commits. Deep Research and document search remain **flag-gated and off by default**.
- Ollama remains for embeddings (`qwen3-embedding:0.6b`) and historical evaluation, not for live chat.

## Dual Learn systems (do not merge casually)

Two catalogs still exist:

1. **Studio** (intended product): `content-studio/` + `frontend/src/lib/studio-content.ts` + `/learn` and `/learn/{subject}/{module}/{lesson}`.
2. **Legacy hardcoded path**: `frontend/src/lib/learn.ts` + localStorage completion. Home “Continue exploring” and `components/learn/lesson-view.tsx` still use this path, including `{n} min read`.

Do not delete the legacy path without an explicit product decision. Home should eventually resume Studio progress instead of `lib/learn.ts`.

## Remaining work — especially AI

Priority for the next AI assistant:

1. **Behaviour and quality on Bedrock**, not new RAG plumbing unless asked. Re-run the local evaluation guide (`ai-service/app/evaluations/README.md`) against Nova Lite; previous Ollama numbers are historical.
2. **Learn tool quality**: search relevance, card ordering, no titles/links in prose, French/English, empty-catalog vs no-match.
3. **Thinking / activity stages**: confirm stream, persistence, replay, and empty/error states; keep stages generic (no prompt leakage).
4. **Platform context handoff** from Learn/company/research into a new chat (`sapio-platform.ts` + Spring grants).
5. **Citation and evidence policy** on Bedrock (financial tools, web, documents). Do not fabricate figures. OECD/Economy series remain closed to AI inference until rights are resolved.
6. **RAG production blockers** stay those in `ai-service/app/evaluations/RAG_ROUTING_RESULTS.md`. Hybrid retrieval is the default. Do not auto-implement a new retrieval stack.
7. **Deep Research** stays behind flags. See `DEEP_RESEARCH.md`.
8. **Curriculum release**: drafts are not published; do not index them into the AI corpus without approval.

Local experiment scripts live under `ai-service/experiments/` (Bedrock probes, LangGraph sketches, ingestion/embedding sketches). Result JSON dumps are gitignored. Root-level `test_parallel.py` / `test_extract_parallel.py` are scratch and were not committed (they read `PARALLEL_API_KEY`).

## Known product issues (Learn / UI)

- Studio catalog subject pages (`/learn/catalog/[subject]`) overlap the homepage chapter accordion.
- A lesson opened at position 0 is treated as in-progress, so Continue Learning can be misleading for a bounce.
- Course and reader chrome is still heavier than Home.
- Auth brand panel can hydrate-mismatch (pre-existing).
- Flyway in `dev` expects Postgres (compose maps 5432/5433). A local DB created before Flyway in dev needs baseline or `docker compose down -v`.
- After this save, apply **V26** on any database that already ran through V25.

## Local run

```bash
docker compose up -d
# backend/
SPRING_PROFILES_ACTIVE=dev ./mvnw spring-boot:run
# frontend/
LEARN_DRAFT_PREVIEW=true npm run dev   # port 3001
# ai-service/
aws sso login --profile sapio-dev
LLM_MODEL=eu.amazon.nova-lite-v1:0 BEDROCK_REGION=eu-west-3 BEDROCK_AWS_PROFILE=sapio-dev \
  .venv/bin/python -m uvicorn app.main:app --host 127.0.0.1 --port 18000
```

Copy `.env.example` files; never commit `.env`. Secrets: `JWT_SECRET`, `FMP_API_KEY`, `SAPIO_FINANCIAL_SERVICE_KEY`, `SAPIO_RAG_STORAGE_SERVICE_KEY`, `LANGSMITH_API_KEY`, `PARALLEL_API_KEY`, AWS credentials.

## Verification from this save (22 December 2026)

- Frontend `npm test` (Node 23): 17 passed
- AI service focused pytest: 201 passed (`test_chat`, `test_bedrock_chat`, context, evidence routing, financial tools, parallel web, thinking evaluation)
- Spring `PlatformRouterTest`: 6 passed; `ConversationStreamingTest`: 20 passed (H2, profile `test`)
- `npm run lint`: 4 errors in `use-sapio-research.ts` (refs during render / setState in effect). That file is unchanged in this save; pre-existing.
- Not run here: full `./mvnw test` (needs Docker for `FlywayMigrationTest`), `npm run build`, live Bedrock or FMP calls
- Excluded from git: `.env`, Bedrock `*_results.json` dumps, Parallel scratch scripts, empty `ai-service/app/tools/init.py`

## Historical notes

The sections below are earlier milestone records. They are not a to-do list for the next assistant.

## Learn Homepage V1 (21 December 2026)

- The Learn homepage uses BoardUI Accordion and determinate Progress Bar source adapted to Sapio tokens and Lucide icons. React Aria powers both primitives. The page reuses Sapio’s Button and field styles and keeps BoardUI styles scoped to Learn.
- The existing subjects appear as chapters in catalog order. Courses are existing modules, linked to their current routes. Overall and chapter progress count the ordered lessons, and a course is complete once all its lessons in that path are complete. Supplemental lessons remain searchable and retain their own progress without changing the core totals.
- Progress uses the signed-in user’s existing Spring Learn API. Continue Learning resumes the most recently updated incomplete core lesson, with the next incomplete lesson in pedagogical order as the fallback. New users see Start Learning. The chapter containing the current lesson opens automatically, and a completed path has no resume action.
- Chrome verified the desktop dark and 390px mobile light views against the preview database at 0/34, 9/34 and 34/34. Checked completed chapters, keyboard expansion, Start and Continue navigation, course links, loading, retry after a simulated failure and supplemental search. TypeScript, targeted ESLint, 17 frontend tests and 6 Spring platform routing tests passed.
- The production content gate is unchanged. The 34-unit path and 17 supplemental routes were checked in explicit local preview. Draft publishing and Sapio AI corpus eligibility still require their existing approval and release decisions. No backend, AI, lesson content, identifiers, or database changes were needed.

## Settings V1 (21 December 2026)

- Redesigned `/settings` with BoardUI’s full-page settings pattern: section navigation, related controls grouped into cards, and segmented appearance choices. Reuses Sapio’s Mulish typography, semantic tokens, shared Button and field styles, and native radio and dialog behavior.
- Profile edits use authenticated `PUT /api/users/me` and refresh the current session’s displayed user. Security reuses `PUT /api/users/me/password` and the existing sign-out flow. Privacy links to the existing per-conversation history controls and confirms account deletion by password before `DELETE /api/users/me`. On success, the browser session is cleared. Existing server-side soft deletion and data cleanup rules still apply. The investment profile links to the existing `/plan/edit` workflow.
- Appearance saves immediately to the existing browser-local `sapio.theme` preference. Existing Light and Dark values and the default Dark theme are preserved. System resolves before first paint and reacts to live OS changes. The sidebar toggle remains a shortcut for choosing an explicit theme.
- No backend or database migration was needed. Appearance does not sync across devices. Email changes, photo uploads, session inventory, bulk history deletion, data export, notifications, and AI, language, or currency preferences are outside this V1 scope. The existing account API still requires both names for a profile edit and retains a soft-deleted account record.
- Validation used a disposable Spring test database. Chrome exercised profile persistence, input errors, pending saves, password changes and refresh-token revocation, theme persistence and OS changes, 390px and 768px widths, and keyboard account deletion. Account isolation was verified with two users. TypeScript, targeted ESLint, 16 frontend regression tests and 39 Spring account, authentication and onboarding tests passed.

## Sapio Learn Application Integration (19 December 2026)

- The validated beta manifest drives 34 core lessons, discipline ordering, prerequisites and previous/next navigation in explicit local preview. The 17 supplemental routes retain separate saved progress and stay outside the beta denominator.
- The [integration report](content-studio/curriculum/learn-beta-integration.md) records focused checks, the isolated loopback preview, and pending approvals. The reviewed lesson content, source ledgers, manifest and Nova dossiers retain their existing revisions.
- Human approval and explicit release authorization remain pending. The development preview does not feed draft content into the production Learn or Sapio AI corpus.

## Global Curriculum Validation (19 December 2026)

- The [global validation report](content-studio/curriculum/global-curriculum-validation.md) and [34-unit manifest proposal](content-studio/curriculum/beta-curriculum-manifest.json) reconcile the four approved draft sequences, 17 supplemental routes and cross-discipline refreshers. The 104 outcomes remain the long-term roadmap.
- The [visual production inventory](content-studio/curriculum/visual-production-inventory.md) consolidates 19 specifications and accessible alternatives. Valuation unit 026 revision 3 aligns the visual EV label with the quoted case convention. Three other lesson revisions restore exact-match glossary terms. Nova's canonical dossiers retain the prior reviewed bytes.
- The [scoped independent review](content-studio/curriculum/global-curriculum-review.md) records exact corrections. The [approval and integration checklist](content-studio/curriculum/beta-approval-and-integration-checklist.md) covers the order mismatch in runtime, historical progress, visual rendering, the stale focused test, and release gates. All content remains in draft.

## Investment Research beta drafts (19 December 2026)

- The [eight-unit sequence and ID crosswalk](content-studio/curriculum/investment-research-beta.md) completes the 34-unit editorial draft set. Six existing lesson paths and quiz item sets remain in place. Two new drafts cover research methodology and monetary policy. Supplemental routes remain available in the draft manifests.
- The [Nova research dossier](content-studio/curriculum/nova-technologies-research.md) and [fundamental research walkthrough](content-studio/curriculum/fundamental-research-walkthrough.md) connect Economy, Industry, Business, Financials, Valuation and Thesis. The verified historical and valuation case files remain unchanged.
- See the [editorial review record](content-studio/curriculum/investment-research-review.md) for precise evidence, checks, revision fingerprints and any open gates. The set remains draft pending human approval.

## Valuation beta draft (19 December 2026)

- Revised seven existing Valuation drafts. The [sequence and ID crosswalk](content-studio/curriculum/valuation-beta.md) lists the units, merged teaching coverage and supplemental routes. Existing lesson IDs and quiz item IDs are retained.
- The [Nova Technologies valuation dossier](content-studio/curriculum/nova-technologies-valuation.md) reuses the verified FY2024–FY2026 statements and adds a hypothetical valuation snapshot, trailing multiples, five-year FCFF forecast, employee-option bridge, sensitivity grid and scenarios.
- The [independent editorial and quantitative review](content-studio/curriculum/valuation-review.md) records the exact revisions and remaining gates. All content remains draft pending human approval.

## Financial Analysis beta draft (19 December 2026)

- Revised nine existing Financial Analysis drafts and added an EPS and share dilution unit. The [ten-unit sequence and ID crosswalk](content-studio/curriculum/financial-analysis-beta.md) documents the proposed growth and capital-efficiency consolidation and retains the supplemental lessons’ IDs and routes.
- [Nova Technologies](content-studio/curriculum/nova-technologies.md) now has reconciled FY2024–FY2026 fictional statements in euros, using selected US GAAP conventions. Independent accounting verification preceded its use in the lessons.
- The [editorial review](content-studio/curriculum/financial-analysis-review.md) records the verified revisions, exercises, consulted sources and remaining approval gates. All content remains draft.

## Investment Foundations beta draft (19 December 2026)

- The approved beta totals 34 units across Investment Foundations (9), Financial Analysis (10), Valuation (7) and Investment Research (8). The 104 target outcomes remain the long-term roadmap.
- The [nine-unit sequence and ID crosswalk](content-studio/curriculum/investment-foundations-beta.md) lists the revised Foundations drafts, consolidation proposals and implications for existing progress. The [Nova Technologies teaching case](content-studio/curriculum/nova-technologies.md) records the fictional company’s issuance, resale and bond examples.
- See the [editorial review](content-studio/curriculum/investment-foundations-review.md) for calculation checks, source rights decisions, findings and pending human approval. All material remains draft.

## Learn curriculum audit (18 December 2026)

- Compared the actual 48 Studio drafts against the Notion roadmap of four disciplines, 15 modules and 104 target outcomes. The outcome audit found 40 fully covered, 39 partial, 15 missing and 10 duplicated.
- The [audit report](content-studio/curriculum/curriculum-audit.md) includes the complete mapping, lesson inventory, source ledger, beta sequence and effort estimate. It inspected 149 quiz items, 42 draft glossary entries and 60 source records across 28 unique URLs. Reopened 27 exact URLs. The AMF PDF needs a stable replacement, and the linked official article is available.
- Four lessons passed an earlier draft-readiness review. The other 44 require a fresh pass. No Studio lesson was published or approved in this audit. Legacy Learn routes remain a separate source-readiness obligation, and a separate deployed content root was outside the audit.
- Next: confirm a beta shortlist of roughly 32 learning units and freeze the existing lesson-ID crosswalk. Start claim-level dossiers for the fundamental research walkthrough, GDP and basic/diluted EPS. Then revise selected lessons, quizzes and glossary entries as a unit and send each exact revision through independent review, human approval and explicit release authorization. Estimated beta effort is 23–34 person-days, excluding approval wait.

## Research MVP finalization (18 December 2026)

- Research Home links to the existing Financial statements and Valuation lessons. Economy already links to Industries. The existing Industries page now opens a selected industry's verified company list through a shareable URL. Company Overview links back to a matched industry and to the existing Business filing and investment thesis workspaces.
- The authenticated reverse lookup uses the existing industry registry and matches SEC CIK, ticker and exchange. Missing, mismatched and ambiguous listings do not become links. The six industry profiles remain drafts, with detail content withheld and the release manifest empty.
- Overview, Financials, Full financial data and Valuation surface official SEC links from the filing evidence already returned by the backend. Financial chart labels now distinguish fiscal periods, and annualized growth uses the elapsed fiscal years between the reported endpoints. SEC-backed prices, charts and multiples that require a price remain unavailable. Valuation still shows available filing-based metrics.
- Browser-reviewed Research Home, Economy, Industries, Companies, Overview, Business, Financials and Valuation. Also opened both Learn lessons and the existing thesis destination, exercised an empty company search, switched light/dark themes and checked 390px layouts for the Economy, Industries, Overview and Financials. Preview: [Research Home](http://127.0.0.1:3230/research).
- The isolated API verified all six associations in both directions, withheld all six draft profiles, served the previously approved 321-observation OECD snapshot with attribution, and withheld GDP readings after public-display permission was disabled for the check. The original decision was restored. Apple FY2026 revenue (USD 478.834B) and net income (USD 132.175B) matched the primary 10-K (accession `0000320193-26-000026`). The price endpoint returned no data and price-dependent P/E remained unavailable. Focused Industry and Business parser tests, backend compilation, TypeScript and targeted lint passed.
- Before a public beta with industry profiles, obtain human approval and explicit release authorization for the exact reviewed files. Confirm the OECD `NonProductionDataflow=true` annotation and approved usage in the intended environment before relying on live synchronization. Deploy with an active SEC catalog, an operator User-Agent and the current migrations. Licensed price history and price-dependent valuation remain outside current coverage. The preview used a disposable database and a small verified company sample, and the financial spot-check covered one issuer and two fields. Business extraction still omits unsupported sections and table layouts, with the original filing available for reference.

## Business Workspace (18 December 2026)

- Company pages now include **Business** at `/company/{symbol}/business`. The tab progressively reveals issuer-reported Business (Item 1), Risk Factors (Item 1A), Management Discussion (Item 7) and, when reliably identified, the segment note from Item 8. It displays the filing period, filing date, accession and official EDGAR document link.
- The authenticated `GET /api/instruments/{symbol}/business` read path resolves a unique SEC issuer via the existing catalog. It finds the newest original 10-K in SEC Submissions, checks older submission indexes when necessary, and shares the existing SEC client's user agent, request spacing, timeout and cooldown. Spring performs extraction with jsoup using the existing ingestion parser's visible-block, TOC and bounded-table rules. React renders only typed text and table cells. There is no model, embedding, AI ingestion, or new service.
- Flyway V25 adds a PostgreSQL cache keyed by CIK. Each payload retains accession, period, filed date, official URL, extraction status, extracted blocks and retrieval timestamp. A per-CIK PostgreSQL lock coalesces concurrent refreshes. The default 24-hour check (`SAPIO_SEC_BUSINESS_FRESHNESS_HOURS`) only downloads the HTML when necessary. Failed refreshes retain the prior readable filing and retry on demand after five minutes. Enable the existing SEC catalog and set `SEC_CATALOG_USER_AGENT` to an organization and contact email before use.
- The [SEC Webmaster FAQ](https://www.sec.gov/about/webmaster-frequently-asked-questions) explicitly allows access and reuse of EDGAR public filings. Sapio uses the primary 10-K and limited disclosure sections, with source attribution under the [SEC dissemination policy](https://www.sec.gov/about/privacy-information). External assets, media, exhibits and other forms are outside this scope. Set `SAPIO_SEC_BUSINESS_CONTENT_REUSE=false` globally or `SAPIO_SEC_BUSINESS_LINK_ONLY_CIKS` to a comma-delimited list of ten-digit CIKs when reuse is restricted. Those requests return metadata and the official link. A previously cached excerpt is cleared on the first gated read. Purge affected cache rows separately if a restriction requires immediate removal at rest.
- All four sections validated from current public filings for Apple (`0000320193-26-000026`), Microsoft (`0001193125-26-323660`), NVIDIA (`0001045810-26-000021`), JPMorgan (`0001628280-26-008131`) and Realty Income (`0000726728-26-000011`). The isolated PostgreSQL-backed API verified authenticated access, matching concurrent cold responses, stable cache hits, unknown tickers, stale content after a failed SEC check and link-only withholding. The targeted parser regression check, backend compilation, TypeScript and targeted ESLint passed.
- Limits: no 10-K/A merging, OCR, exhibit parsing or cross-document incorporation. Unsupported or ambiguous sections and complex table layouts may be omitted. The official filing remains the source for full context. Preview: [Apple Business Workspace](http://127.0.0.1:3230/company/AAPL/business) using the isolated local backend and database. Desktop light and dark themes, keyboard disclosures, progressive reading, and 390px mobile overflow were checked in the browser.

## Industry editorial review (18 December 2026)

- Independently reviewed all six English Industry profiles against the issuer filings and official NIST, FDIC, Nareit, Census and EIA references. Revised each draft to version 2. The review report records corrections, evidence and before/after SHA-256 digests.
- Changed only the six `content-studio/industries/*/profile.json` drafts, their `README.md`, `research.md` and `review.md`, and this handoff. The six curated SEC associations remain suitable as examples. ConocoPhillips is an upstream example despite its filed SIC label.
- All six editorial verdicts are pass. The release manifest is empty and human approval and explicit publication authorization are pending. Next, record those decisions against the exact revision 2 digests before activating content for the Industry Workspace.

## Industry Foundation & Content (18 December 2026)

- One Spring registry at `backend/src/main/resources/industries/registry.json` retains 11 sectors and records stable IDs, slugs and verified listing evidence for six industries. The existing Industries entry reads the authenticated directory and displays draft availability. No detailed workspace UI or database migration was introduced.
- `backend/src/main/java/com/quantora/backend/industry/` exposes `GET /api/industries`, `GET /api/industries/{slug}` and `GET /api/industries/{slug}/companies`. The detail endpoint returns null content for drafts. The release manifest only activates human-approved and authorized versions with the exact reviewed SHA-256. It is empty.
- `content-studio/industries/` contains six structured English profile drafts, a source dossier and the review queue with file digests. The profiles cover business models, value chains, drivers, risks, metrics and research questions. The independent editorial review is recorded above. Human approval and explicit publication authorization remain pending. No draft was added to the runtime classpath or AI indexes.
- The six examples are NVDA, MSFT, JPM, COP, TGT and O. Filing SIC and business evidence were verified and the exact ticker, exchange and CIK were checked against the public SEC file. Runtime resolution reuses the PostgreSQL SEC catalog and existing ticker path. Unmatched listings are omitted and ambiguous listings do not get a link. XOM was skipped after its exact listing was absent in the checked SEC snapshot.
- Two focused backend tests passed. TypeScript and targeted lint checks passed. Authenticated API smoke checks against disposable PostgreSQL verified all 11 sectors, six draft responses and six SEC-resolved links. Unknown slugs returned 404 and unauthenticated access returned 401. The running backend and database were not changed.
- Next: seek explicit human release decisions and use approved files to build the detailed Industry Workspace. Reassess issuer associations when businesses or listings change. No automatic SIC classifier is in use.

## Complete US Country Workspace (18 December 2026)

- The US Overview presents GDP, CPI, unemployment and the 10-year Treasury yield as four KPI cards with real sparklines. Economic context compares only adjacent comparable observations from the same authorized series. The four topic sections explain all nine indicators, followed by conditional industry examples and a source-linked structural profile. The industry link opens the existing sector directory.
- The Indicators view groups the same backend registry into monetary policy and rates, growth and activity, prices and labour, and public finances. Shared formatting handles monthly, quarterly and annual reference periods, percent per annum and percent of GDP. Annual controls show 3Y/5Y windows through the last completed calendar year and preserve missing years. Chart tooltips distinguish provisional flags from a local revision and never join missing periods. The shared source disclosure uses the registered attribution, retrieval date, producer, series link and methodology.
- Changes are limited to `frontend/src/components/research/economy/` and the typed contract in `frontend/src/lib/economy.ts`. Reuses the existing Economy API, query hook, navigation, skeletons and Recharts container. The overview history is reused for context and sparklines.
- Verified all nine charts against 321 approved OECD observations in disposable PostgreSQL using the real Spring API, with annual chart gaps, range controls, attribution, a restricted yield, desktop light/dark layouts and a 390px mobile viewport. TypeScript and targeted ESLint passed. Preview: `http://127.0.0.1:3229/research/economy/usa`. The usual backend and database were untouched.
- The OECD `NonProductionDataflow=true` annotation remains unresolved and AI rights remain closed. The next step is to verify the approved data and attribution in the intended deployment. No additional series, countries or integrations were introduced.

## Extended OECD US indicators (18 December 2026)

- V24 adds six approved US indicators: 10-year Treasury yield, industrial production growth, nominal manufacturing hourly earnings growth, general government gross debt, fiscal balance and net interest spending. The latter three are annual ratios to GDP. Exact series keys, official sources and per-use conditions are in `backend/ECONOMY.md` and the audit indicator registry.
- The existing OECD adapter, rights gates, sync, observation/revision storage and authenticated read API are reused. Registry-defined dimension order handles FINMARK, KEI and the public-finance flow. Annual imports end at the last completed calendar year. API observations include a local revision marker alongside the existing provider status. The three original series are unchanged.
- Disposable PostgreSQL verified 187 new observations and all 134 core observations. Two repeated live imports left checksums unchanged, with zero new, changed or revision rows. All 24 migrations applied and both focused Economy tests passed. The running backend and tunneled database were not touched.
- The Fed policy target and a compatible licensed two-year yield were not verified, so no yield spread is exposed. Retail volume producer/deflator and third-party confidence reuse remain unverified. PCE inflation and broader wage measures were deferred. AI inference and retention remain disabled. The `NonProductionDataflow=true` annotation appears on all three pinned flows and remains unresolved.
- Next: extend the Country Workspace to format annual periods, the new units and categories before activating these series against the production UI. Keep synchronization opt-in and retain capture of original OECD flags and source attribution.

## US Country Workspace (18 December 2026)

- Economy discovery loads the authenticated country directory. The US workspace is at `/research/economy/usa` with Overview and Indicators. Outline and routes live under `frontend/src/app/(app)/research/economy`. Workspace components and educational presentation live in `frontend/src/components/research/economy`, and the typed authenticated contract lives in `frontend/src/lib/economy.ts`.
- Reuses the shared Research layout, BoardUI-derived Research Skeleton, Sapio Button, shadcn ChartContainer and Recharts. The Economy layout retains country discovery during navigation. Overview is shared across tabs. Historical ranges are fetched on demand and a completed identical range is reused in the workspace.
- Three overview cards show authorized GDP, inflation and unemployment with reference periods, measurement conventions, sparklines and source disclosures. Detailed charts offer calendar-based 1Y, 3Y and 5Y windows, separate unavailable periods, show isolated observations and expose tooltip values and statuses. Currently KEI supplies no publication dates or provider revision indicator in the read contract. The UI displays only reported flags and dates.
- Verified in the local browser using the approved 134-observation OECD snapshot reloaded into disposable PostgreSQL and the real Spring Economy API. Checks covered Economy-to-US navigation, overview and indicator readings, range selection, attribution, loading, gaps, desktop Dark Mode, a 390px Light Mode viewport and withholding a restricted reading. TypeScript and targeted ESLint passed. The preview is `http://127.0.0.1:3228/research/economy/usa`. The usual backend and tunneled database were not touched.
- OECD's `NonProductionDataflow=true` annotation remains unresolved. Existing display gates and independent restrictions on AI inference and AI answer retention remain in force. No new indicators, providers, countries or AI integrations were added. Next, validate the API and attribution in the intended deployment and link approved Learn material when relevant lessons become available.

## US Economy licensing review and live import (18 December 2026)

- V23 records conditional approvals for retrieval, PostgreSQL storage, public display, commercial use and derived calculations for the three exact US KEI 4.0 series. Section 3 and the BEA/BLS published reuse terms support the decision with required OECD and producer credit. AI inference and answer retention remain unverified and disabled.
- OECD Data Explorer currently publishes KEI 4.0, and the latest dataflow structure and pinned series requests worked. `NonProductionDataflow=true` remains an operational uncertainty. Preserve the version pin, last-good behavior and opt-in sync defaults.
- Live isolated import created 134 rows (19 GDP, 57 CPI, 58 unemployment). Authenticated API responses verified attribution, actual retrieval dates and historical gaps. Repeating the same windows added zero rows and created zero revisions. Two focused tests passed and all 23 migrations applied in disposable PostgreSQL 17/pgvector. The running database was untouched.
- The API is ready for the US Country Workspace. Show source credit, dates and time-series gaps. Review the activation steps, full evidence and coverage table in `backend/ECONOMY.md`. This section supersedes the earlier US launch holds below. Yield coverage and AI remain deferred.

## US Economic Data Foundation (18 December 2026)

- Spring Boot serves Economy from PostgreSQL with a separate OECD adapter, strict SDMX-CSV 2 validation, a versioned registry and a scheduled synchronization service. Flyway V22 records country, indicator, series, rights, synchronization attempts, current observations and prior values when observations are revised. It seeds only definitions and unverified rights. No real OECD values or runtime mock data are seeded.
- The US registry pins OECD KEI `OECD.SDD.STES,DSD_KEI@DF_KEI` version `4.0` and keys `USA.Q.B1GQ_Q.GR._T.Y.G1` (non-annualized real GDP, q/q), `USA.M.CP.GR._Z._Z.GY` (all-items CPI-U, y/y), and `USA.M.UNEMP.PT_LF._T.Y._Z` (adjusted unemployment rate). GDP upstream publisher remains a candidate. The yield and policy rates are deferred.
- The authenticated read API is `GET /api/economy/countries`, `/{countryCode}/overview`, `/{countryCode}/indicators` and `/{countryCode}/indicators/{indicatorId}/observations` beneath that prefix. History supports bounded `from`/`to` dates, decimal values, observation/availability statuses, provenance and explicit nulls. Missing periods are not filled. Publication dates remain null unless sourced. The read path only queries PostgreSQL.
- Sync is off by default. After authorization, opt in with `SAPIO_ECONOMY_SYNC_ENABLED=true` and `SAPIO_ECONOMY_INITIAL_IMPORT=true` for the first backfill. Default windows are five years initially and 24 months for ongoing revisions. Daily checks use a PostgreSQL advisory lock, preserve the latest valid data on failures, and honor shared throttling cooldowns.
- Until exact rights and the OECD feed status are confirmed, leave all series decisions unverified and the job off. Feed approval, retrieval and storage are required for import. Storage and public display approvals are required to return numeric observations. Commercial mode also requires commercial permission and is the default. Derived calculations, AI inference and retention have separate rights records. No AI read path is implemented. See `backend/ECONOMY.md` for the review process, configuration, local startup and API details.
- Verification compiled the backend and ran two focused tests using synthetic observations. All 22 Flyway migrations applied to a disposable PostgreSQL 17/pgvector database. Checks covered parsing, missing values, license checks, duplicate-run protection, idempotency, revisions, cooldown, last-good reads and historical API contracts. The running backend and tunneled database were not touched. No live OECD ingestion was attempted.
- Next: confirm storage/display permissions and the supported series with OECD, then run a small approved US import and build the Country Workspace Overview and Indicators. Keep the existing Research navigation and defer AI until rights and citation evidence are independently resolved.

## Economy — OECD audit and proof of concept (18 December 2026)

- OECD is technically viable as the sole macro provider for the MVP. The official latest KEI dataflow is `OECD.SDD.STES / DSD_KEI@DF_KEI / 4.0`. The isolated Python POC fetched 584 numeric observations for twelve exact USA/FRA/DEU series across roughly five years. Exact keys are area plus `Q.B1GQ_Q.GR._T.Y.G1`, `M.CP.GR._Z._Z.GY`, `M.UNEMP.PT_LF._T.Y._Z`, and `M.IRLT.PA._Z._Z._Z`.
- USA CPI and unemployment have missing months. French CPI on the tested key ends in December 2025, and 15 German GDP observations are provisional. A US YoY CPI calculation from published index values matched the published growth rate. The constraint includes distinct EA, EA20 and OECD codes with different exact-key coverage, and supplies no world aggregate. KEI does not expose publication dates per observation. Treat policy rates, forecasts and provider vintages as separate data.
- The OECD Terms section 3 grants broad reuse where no extra restrictions apply. Hold production display, storage, redistribution and derivatives until the exact upstream rights and attribution are verified. The public JSON response also carries `NonProductionDataflow=true`. Confirm its meaning and the supported flow with OECD. Keep inference, Deep Research and AI answer retention independently disabled pending permissions and evidence policy. The existing AI macro evidence rules require verified original publisher and publication date.
- Recommended next milestone is the US Economic Data Foundation. After confirming permissions and flow support, create one Spring Boot adapter and a scheduled PostgreSQL sync with decimal observations, source provenance, usage gates and last-known-good retention. Start with US real GDP, headline CPI and unemployment, and add yields after the benchmark check. Use SDMX-CSV 2 with labels, pinned keys, small grouped downloads, and a shared rate budget. Preserve the existing Research layout and keep OECD calls off the frontend read path.
- Audit, rights matrix, exact indicator registry, reproducible script and HTTP evidence are in `/Users/irvanassiakoley/Documents/Codex/2026-12-17/referenced-chatgpt-conversation-this-is-an/outputs/oecd-economy/`. The report includes an unsent clarification draft. No application services, prices, SEC, AI, publication ingestion or tunneled database were modified.

## Research Workspace — Phase 1

- Research is one sidebar destination with four nested spaces: `/research`, `/research/economy`, `/research/industries`, and `/research/companies`. A shared layout links the spaces and the topbar breadcrumb follows the current destination. Existing company URLs and inbound Research links keep working.
- Research Home centers the shared SEC company search, gives the three exploration paths equal prominence, and shows recent visits with existing continuation links and thesis status. The Companies route owns the existing search results, exchange filter, server pagination, and watchlist controls. Company pages, SEC integration, and financial logic were untouched.
- Economy presents Global Economy and Explore Countries as entry points and outlines the topics each can support. Industries groups illustrative industry examples under the existing 11 sector labels. Country profiles, economic indicators, industry analysis, and sector-to-company mappings are not enabled. The directory continues to use verified exchange metadata.
- Local preview uses an isolated snapshot of the SEC catalog and fixture account history/watchlist. Browser checks covered desktop light and dark, a 390px mobile viewport, navigation, Economy anchors, industry disclosure, SEC search and company links, exchange filtering, pagination, and watchlist toggles.
- Recommended next milestone: build one source-backed country profile and one industry detail page using the existing exploration structure. Verify company classifications before connecting industry pages to directory filters.

## SEC company catalog milestone

- Flyway V21 adds SEC issuer, listing, and refresh tables. Issuers are keyed by CIK. Listing identity uses CIK, ticker, and normalized exchange, retaining collisions so callers can detect ambiguity. No user-owned records were rewritten.
- Global search and Research use the PostgreSQL-only routes `GET /api/instruments?source=sec&q=...`, `GET /api/instruments/catalog` (name/ticker, exchange, page, size), and `GET /api/instruments/catalog/lookup` (bounded exact symbols for recent visits). The existing `GET /api/instruments?q=...` remains the explicit legacy lookup for Portfolio. Company details, quotes, statements, and AI continue using the configured legacy adapter. The provider interfaces separate catalog reads, statements, and historical price responsibilities.
- For the first import, configure Spring with `SEC_CATALOG_REFRESH_ENABLED=true` and `SEC_CATALOG_USER_AGENT="Organization monitored-email@example.com"`, replacing the example with the operator's real organization and monitored contact. Restart Spring after Flyway V21. The importer attempts startup refresh shortly after boot, polls hourly, and refreshes a healthy snapshot roughly daily. PostgreSQL coordinates normal refresh attempts across instances. Disabled refresh still allows reads from a previously imported catalog. Before the first successful import catalog endpoints return 503.
- The importer reads the official SEC exchange association file. It validates shape, values, and size before transactional replacement. PostgreSQL readers see a complete prior or replacement snapshot. Issues are logged and leave the last valid snapshot readable. An exceptional contraction needs operator review. Distinct share-class symbols remain distinct. Ambiguous symbols and listings the current ticker route cannot represent stay visible without ticker-only navigation or watchlist actions.
- Exchange is the only discovery facet verified by this feed. The feed supplies no sector, country, trading currency, instrument type, prices, or logos. Catalog surfaces use initials directly without resolving a logo through the FMP-backed profile endpoint. Catalog requests have no FMP fallback.
- Next: verify production coverage with the operator's SEC contact, then add a separate SEC Submissions and Company Facts adapter with filing provenance and versioned concept mappings. Defer listing-aware portfolio/watchlist keys and historical-price provider selection.

## SEC fundamentals milestone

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

## Deep Research V1

The implementation spans a dedicated FastAPI LangGraph workflow, Spring-owned
research runs and conversation persistence, and a Deep Research mode in Sapio AI.
Development flags default to disabled. The [Deep Research runbook](DEEP_RESEARCH.md)
covers setup, budgets, endpoints, recovery guarantees and known gaps.

RAG V1 is committed on `feature/learn` through `0f93d8f`. The
[RAG evaluation](ai-service/app/evaluations/RAG_ROUTING_RESULTS.md) remains the
basis for production release blockers. Hybrid retrieval is the default.

---

## Historical ingestion handoff

### State at the original ingestion handoff

- Branch `feature/learn`. The ingestion, embedding and pgvector changes are local and uncommitted. Preserve the existing working tree.
- Python ingestion produces versioned chunks with stable identities, hashes and source metadata. Qwen3-Embedding:0.6b via Ollama embeds queries and document batches. Financial retrieval instructions apply only to queries.
- Spring Boot persists documents, chunks and versioned `VECTOR(1024)` embeddings. Flyway V17 was applied locally on PostgreSQL 17 with pgvector 0.8.2, reusing the existing volume. User, conversation and message counts matched before and after the migration.
- Storage is available through an explicit internal client. Corpus population, retrieval and chat integration are still pending.

## Files and internal contract

| Area | Files |
| --- | --- |
| Ingestion and identities | `ai-service/app/ingestion/{models,service,chunking}.py` |
| Embedding service | `ai-service/app/services/embedding_service.py` |
| Storage client | `ai-service/app/clients/rag_storage.py` |
| Spring storage | `backend/src/main/java/com/quantora/backend/rag/{RagIndexController,RagIndexService}.java` |
| Schema | `backend/src/main/resources/db/migration/V17__add_rag_vector_storage.sql` |
| Setup | `docker-compose.yml`, `backend/README.md`, root and AI `.env.example` |

- `POST /internal/ai/rag/index` requires `X-Rag-Storage-Service-Key`. Set the same `SAPIO_RAG_STORAGE_SERVICE_KEY` (at least 32 bytes) in both services, and point `RAG_STORAGE_BASE_URL` to Spring's private URL. Keep the route off public proxies.
- Send `document`, nullable `owner_id`, `storage_authorized: true`, `embedding` and 1–32 `chunks` entries of `{chunk, vector}`, within 512 KiB. Embedding identity includes provider, model, immutable model revision, dimensions and preprocessing version.
- Response fields are `documentKey`, `chunksInserted` and `embeddingsInserted`. Conflicts return HTTP 409. A request without the storage key was verified to return HTTP 403.

## Architecture and limitations

- Document uniqueness is scoped to owner, logical ID and version. Chunk identity and ordinal are unique within each document version. Different embedding revisions and preprocessing versions coexist.
- Identical retries are no-ops. The transaction covers one batch. A document spanning several batches can be partially populated.
- Public storage is limited to published, approved Learn material. External documents require an active private owner and an attestation of storage rights. Account deletion purges private documents and vectors. The write service trusts the authenticated worker's attestation and supplied model revision.
- Existing versions are retained. The schema has no active-version or ingestion-complete marker, retrieval endpoint or vector index.

## Existing verification

- `FlywayMigrationTest`: 8 passing on PostgreSQL with pgvector, covering migration, idempotency, conflicts and rollback, vector validation, model revisions and access boundaries.
- `ConversationApiTest` and `AccountDeletionAtomicityTest`: 7 passing.
- `test_document_ingestion.py`, `test_embedding_service.py` and `test_rag_storage.py` under `ai-service/tests/`: 23 passing, including mocked transport and error redaction.

## Next step — exact semantic retrieval with pgvector

1. Embed the query via Python's `EmbeddingService.embed_query()`. Pass its vector and full embedding identity to a secured internal Spring read endpoint. Bind private access to a trusted user identity from the authenticated backend flow.
2. Validate the query vector and bound `topK`. Use a parameterized query joining embeddings, chunks and documents. Filter by exact embedding identity and restrict candidates to eligible public Learn documents and the requesting user's private documents.
3. Define which complete document versions are searchable before serving results. Rank eligible chunks by exact cosine distance (`<=>`) with a stable tie-breaker. Reject zero-norm query vectors and exclude zero-norm stored vectors from cosine ranking.
4. Return chunk text, distance, identity and provenance. Test exact ranking, access isolation, revision compatibility, version eligibility and empty results on PostgreSQL. Defer HNSW, hybrid search and chat integration.
