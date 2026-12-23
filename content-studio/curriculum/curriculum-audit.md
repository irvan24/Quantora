# Sapio Learn curriculum audit

Historical audit of the earlier 48-draft inventory. The approved 34-unit scope and current integration status are recorded in the [global validation](global-curriculum-validation.md).

18 December 2026 · Editorial planning

## Recommendation

Keep the four-discipline, 15-module roadmap as a map of learning outcomes. Ship a focused beta path of roughly 30–34 learning units that ends with a learner independently reading a filing, building a valuation range and recording a falsifiable thesis. Multiple target outcomes can live inside one existing lesson. Require a verified source dossier and human release approval for every beta unit.

Target source: [Sapio Learn curriculum roadmap](https://app.notion.com/p/43a65808a41f814d8aa1d8587b0de5d7). Inventory source: the repository's [Content Studio](../README.md), Learn reader, routing and progress implementation. **Full** means the core outcome is taught with explanation and application. **Partial** means a meaningful component is taught but the stated skill remains incomplete. **Missing** means there is no material instruction toward that outcome. **Duplicate** means outcomes should share one canonical lesson or activity. Coverage is separate from editorial or publication readiness. B denotes a beta outcome, often embedded in another lesson. Later denotes a post-beta outcome.

## Audit at a glance

The roadmap contains **40 fully covered**, **39 partially covered**, **15 missing** and **10 duplicated** outcomes. These counts describe coverage, not the number of lessons to write.

The previous 12-lesson MVP memo confirms the compounding pilot and records the other eleven slots as unrecovered. The proposed 32-unit beta is an editorial recommendation awaiting agreement. [Prior MVP memo](mvp.md)

The current Studio inventory contains **48 draft lessons in 12 draft modules**, 149 quiz items across 48 quizzes and 42 draft glossary entries. All 48 have source lists, 48 have research dossiers, and 48 have review records. There are 60 source records across 28 unique URLs. This audit reopened 27 exact URLs and found an official replacement for the one AMF PDF URL it could not reopen. Four review files record a pass for draft readiness (001–004). The other 44 explicitly require changes and a fresh lesson-level pass after author edits. The 220 file digests listed for those 44 reviews matched the current files. No review verdict establishes human approval or production availability. The Learn reader keeps the development draft preview opt-in and reads published Studio material from a configured published root. The separate static reader defines eight legacy topics: Risk & return, Diversification, ETFs, Stocks, Compound growth, Financial statements, Valuation and Investment thesis. They are outside the 48 Studio units. Compound growth can redirect to the Studio lesson when that content is configured. The 42 Studio glossary entries are all referenced, through 72 lesson-term links.

## Teaching and assessment

- Start with 001–004. These teach through explicit objectives and distinctions, including issuer vs seller proceeds, bid vs ask, inflation vs disinflation and simple vs compound interest. Teach assets, risk and portfolio exposure before asking a learner to compare businesses. Beta does not depend on new interactive diagrams.
- Most later drafts contain one compact worked case, one follow-up and three items. Two items commonly ask about the central idea or takeaway using generic distractors. Replace those in the beta with a new calculation, a plausible near-miss interpretation and a filing or provenance task. Retain the unpaid invoice across statements (020), why dilution need not destroy value (005), the near-term debt payment question (024) and delayed payment in discounting (033). Explain why each material distractor fails.
- Add conceptual prerequisites across modules. Put 016 before the statement trio, 017 before 021, 020/024 and 026/027 before 033, 041/042 before the research capstone, and 029/031/032 before a peer comparison. The draft's module-local chains leave several entry lessons without cross-discipline prerequisites. Bonds need not precede ETF structure.
- Reuse one fictional issuer case across Business, Financials, Valuation and Theses. Supplement it with an attributed filing navigation exercise in Research. Require currency, unit, period, accounting basis and form/accession in the learner's evidence log. Supply clearly fictional price inputs or an authorized dated source so existing price restrictions remain intact.
- Keep existing glossary IDs. Add or deepen EPS/dilution, EBIT/EBITDA, accrual, working capital, ROE/ROA/ROIC, leverage, liquidity/solvency, market cap, multiples, WACC, GDP, policy rate, segment and thesis terms where introduced. Link new terms to the owning lesson and exact source.
- Outcomes missing or underspecified in both outlines include fiscal vs calendar periods and TTM, point-in-time vs duration data, restatements/amendments and as-of dates, unit/currency/FX, non-GAAP reconciliations, negative or near-zero denominators, split-adjusted vs raw share data, and survivorship/look-ahead bias. Teach period, units, provenance and comparability in the beta filing case. Defer deeper data-quality cases. Explain US GAAP and IFRS differences when material. Introduce percent vs percentage points at first use.

## Source assessment and release gates

The draft records consistently favor public regulators and recognized educational sources and declare reference-only use. A reachable URL, publisher name and historical consulted flag cannot establish claim-level support. This audit reopened existing URLs, checked source roles and inspected lesson claims and examples. A revision-specific source and financial review remains necessary before release.

| Priority | Examples to resolve before release |
|---|---|
| High | The SEC Financial Statements guide supports the statement framework in 017–021. Add source support for cost behavior (014), CAGR and negative bases (022), and FCF conventions (024). SEC guidance distinguishes EBIT/EBITDA reconciled to net income and explains FCF limitations in US issuer reporting. Label variants and reconcile them in the teaching case. [SEC non-GAAP interpretations, questions 102.07, 103.01 and 103.02](https://www.sec.gov/rules-regulations/staff-guidance/corporation-finance-interpretations/non-gaap-financial-measures) |
| High | The SEC risk page directly supports 009, and only part of the ownership and coupon mechanics in 005–006. Add instrument-specific references. The 001 AMF PDF URL could not be reopened in this session. The matching official article and the SEC bond guide are available. [AMF bond guide](https://www.amf-france.org/fr/espace-epargnants/comprendre-les-produits-financiers/actions-obligations/obligations/comprendre-les-obligations-avant-dinvestir) · [Investor.gov bonds](https://www.investor.gov/introduction-investing/investing-basics/investment-products/bonds-or-fixed-income-products/bonds) |
| High | The 10-K guide is strong for report anatomy in 016/042 and locating originals in 041. It does not establish a general theory of business models (013), moat persistence (037), rival hypotheses (047) or how to monitor a thesis (048). Keep it as a locator, add primary evidence to empirical examples, and label Sapio's research methods as original exercises where appropriate. [SEC Form 10-K](https://www.sec.gov/about/forms/form10-k.pdf) · [SEC 10-K guide](https://www.sec.gov/answers/reada10k.htm) |
| High | OpenStax DCF supports discounting in 033 and only parts of expectations in 025 or sensitivity in 036/046. Pin specific sections or primary materials for those claims. The NYU definitions page is useful for formulas in 026/029–032. Record the precise numerator, denominator and convention. Pair 034's CFO-minus-capex example with the FCFF definition and recipient/rate match. [OpenStax DCF](https://openstax.org/books/principles-finance-2e/pages/11-3-discounted-cash-flow-dcf-model) · [Damodaran definitions](https://pages.stern.nyu.edu/~adamodar/New_Home_Page/definitions.html) · [Damodaran cash flows](https://pages.stern.nyu.edu/~adamodar/New_Home_Page/littlebook/cashflows.htm) |
| High | Use IAS 33 as an IFRS reference for EPS and check ASC 260 and the exact US filing where US GAAP is taught. Use BLS for labor definitions and the Fed for US policy. Select the exact BEA release/version and OECD series metadata for real plotted values. [IAS 33](https://www.ifrs.org/issued-standards/list-of-standards/ias-33-earnings-per-share/) · [BLS CPS definitions](https://www.bls.gov/cps/definitions.htm) · [Federal Reserve monetary policy](https://www.federalreserve.gov/monetarypolicy/monetary-policy-what-are-its-goals-how-does-it-work.htm) |
| High | The legacy Research-linked lessons on financial statements and valuation have no structured Studio source dossier in their static lesson objects. Audit these separately before claiming complete source coverage for the user-facing library. The 48 counted here are Studio files. A separate deployed content root was outside this audit. |

Rights rules for the revision packet:

- SEC government material and public EDGAR filing content are generally available for reuse under the SEC's published guidance. Cite the source, retain filing context and check separately for excluded artwork, logos, exhibits and other third-party elements. [SEC reuse FAQ](https://www.sec.gov/about/webmaster-frequently-asked-questions) · [SEC dissemination policy](https://www.sec.gov/about/privacy-information)
- Both OpenStax Finance editions and Psychology 2e state CC BY-NC-SA 4.0. Use hyperlinks and independently written explanations with fictional calculations. Commercial reproduction or adaptation of book text, figures or textbook examples requires separate clearance. IFRS standards are for reference here. Reproducing or integrating standards or taxonomy requires separate review and permission where applicable. [OpenStax Finance](https://openstax.org/books/principles-finance/pages/preface) · [OpenStax Finance 2e](https://openstax.org/books/principles-finance-2e/pages/preface) · [OpenStax Psychology 2e](https://openstax.org/books/psychology-2e/pages/preface) · [IFRS licensing](https://www.ifrs.org/use-around-the-world/adoption-and-copyright/)
- Track original producers when a portal republishes data. FRED CPIAUCSL identifies BLS and is seasonally adjusted. Recheck attribution, exceptions, transformation and series terms before showing historical data. Keep OECD written material, numerical data and third-party material in separate rights decisions. Apply the 2023 governance chapter's edition notice and pre-July-2024 terms. [FRED CPIAUCSL](https://fred.stlouisfed.org/series/CPIAUCSL) · [BLS copyright](https://www.bls.gov/opub/copyright-information.htm) · [OECD open access](https://www.oecd.org/en/about/oecd-open-by-default-policy.html)
- Keep AMF, ECB, NYU, HBS, SIPC and IRS material as linked evidence where asset terms are unclear. Write all explanatory prose, examples and graphics independently. Keep IRS and SIPC context US-specific. Verify exact asset terms before copying material. The audit grants no new display, storage, training or redistribution rights.

## Recommended curriculum and beta delivery

| Discipline | Beta learning units | Follow-up after beta |
|---|---|---|
| Investment Foundations | About 9. Use 001–007 and 009–011 as the core with funds/index outcomes joined, risk/correlation together, and integrate asset exposure and fee basics into existing units. | IPO and market plumbing depth, commodities, REITs, separate fund products, advanced portfolio performance and jurisdiction-specific investor protection. |
| Financial Analysis | About 9. Business economics with segments and cost behavior, report orientation, the three statements, statement connections, growth/EPS, cash/debt and margins/capital efficiency (combine shorter assessed units). | Detailed consolidation, accounting adjustments, sector-specific ratios and broader case studies. Preserve 015 for cases that need it. |
| Valuation | About 6. Price vs value, market cap/EV, discounting, P/E, peer comparison with EV/EBITDA, and a short DCF with explicit uncertainty. | Dedicated WACC, detailed FCFF, terminal model comparisons, expectations, FCF yield, valuation of financial firms and simulations. |
| Investment Research | About 8. Macro orientation including GDP, industry structure, business/management evidence, fundamental methodology, source checks and 10-K walkthrough, comparing peers, testable thesis and monitoring. Reuse 037–048 selectively and fold red flags, bias and scenarios into the investigation. | Deeper macro transmission, lifecycle/value-chain and sector metrics, geographic exposure, cross-sector cases and guided paths. |

Plan for roughly **32 units**. Prioritize a source-researched method introduction, a real/nominal GDP application, and EPS/dilution depth as the largest additions. Existing adjacent lessons can absorb the other high-priority outcomes. One independent capstone can assess filing navigation, period normalization, peer selection, uncertainty and counterarguments.

| Work stream | Beta effort estimate |
|---|---:|
| Confirm syllabus and prepare claim-level dossiers | 5–7 editor-days |
| Revise and combine units, deepen examples and write the few missing units | 7–10 editor-days |
| Replace generic quizzes, link glossary terms and assemble the shared case | 4–6 editor-days |
| Independent financial review, example recalculation, rights and human approval preparation | 5–8 reviewer-days |
| Private Studio integration and identifier/progress verification | 2–3 editor-days |

Total **23–34 person-days** for the selected beta, with human approval turnaround separate. Allow more for original visuals or rights requests. For later planning, budget 0.5–1.5 person-days per substantial revision and 1.5–3 per new standalone unit, including review.

Sequence: freeze the shortlist and prerequisite graph → research evidence for beta blockers → revise lessons, quizzes and glossary together → review calculations, rights, neutrality and exact revision digests → obtain human approval → privately integrate → obtain release authorization for the approved versions. Keep lesson IDs and existing quiz question IDs where the objective remains the same. Course paths depend on module and slug, so keep current locations or add a compatibility redirect in a separately authorized implementation. For a merge, keep the canonical existing ID and plan for readers with progress under the retired ID. Give genuinely new outcomes new IDs. The progress API and quiz history use lessonId, so preserve the meaning of each ID.

## Current curriculum inventory

Source numbers refer to the audit table below. The objective, worked example and quiz were used to assess scope. All listed units are drafts.

| ID and lesson | Module | Quiz items | Glossary links | Sources |
|---|---|---:|---:|---|
| [001](../courses/foundations/understanding-investing/what-is-investing/lesson.md) What is investing? | understanding-investing | 4 | 8 | S16, S23, S13 |
| [002](../courses/foundations/understanding-investing/financial-markets/lesson.md) How financial markets work | understanding-investing | 5 | 10 | S4, S22, S20 |
| [003](../courses/foundations/understanding-investing/compound-interest/lesson.md) The power of compounding | understanding-investing | 4 | 5 | S21, S7 |
| [004](../courses/foundations/understanding-investing/inflation/lesson.md) Inflation & purchasing power | understanding-investing | 4 | 5 | S14, S1 |
| [005](../courses/foundations/investment-assets/stocks/lesson.md) Stocks | investment-assets | 3 | 1 | S23 |
| [006](../courses/foundations/investment-assets/bonds/lesson.md) Bonds | investment-assets | 3 | 1 | S23 |
| [007](../courses/foundations/investment-assets/etfs-and-index-funds/lesson.md) ETFs & index funds | investment-assets | 3 | 1 | S17 |
| [008](../courses/foundations/investment-assets/understanding-asset-classes/lesson.md) Understanding asset classes | investment-assets | 3 | 1 | S16 |
| [009](../courses/foundations/risk-and-portfolio-fundamentals/risk-and-return/lesson.md) Risk & return | risk-and-portfolio-fundamentals | 3 | 1 | S23 |
| [010](../courses/foundations/risk-and-portfolio-fundamentals/diversification/lesson.md) Diversification | risk-and-portfolio-fundamentals | 3 | 1 | S16 |
| [011](../courses/foundations/risk-and-portfolio-fundamentals/portfolio-fundamentals/lesson.md) Portfolio fundamentals | risk-and-portfolio-fundamentals | 3 | 1 | S16 |
| [012](../courses/foundations/risk-and-portfolio-fundamentals/fees-taxes-and-investor-protection/lesson.md) Fees, taxes & investor protection | risk-and-portfolio-fundamentals | 3 | 1 | S18, S28, S24 |
| [013](../courses/financial-analysis/understanding-businesses/business-models/lesson.md) Business models | understanding-businesses | 3 | 1 | S19 |
| [014](../courses/financial-analysis/understanding-businesses/revenue-and-cost-structure/lesson.md) Revenue & cost structure | understanding-businesses | 3 | 1 | S27 |
| [015](../courses/financial-analysis/understanding-businesses/corporate-structure/lesson.md) Corporate structure | understanding-businesses | 3 | 1 | S15 |
| [016](../courses/financial-analysis/understanding-businesses/financial-reports/lesson.md) Financial reports | understanding-businesses | 3 | 1 | S19 |
| [017](../courses/financial-analysis/financial-statements/income-statement/lesson.md) Income statement | financial-statements | 3 | 1 | S27 |
| [018](../courses/financial-analysis/financial-statements/balance-sheet/lesson.md) Balance sheet | financial-statements | 3 | 1 | S27 |
| [019](../courses/financial-analysis/financial-statements/cash-flow-statement/lesson.md) Cash flow statement | financial-statements | 3 | 1 | S27 |
| [020](../courses/financial-analysis/financial-statements/connecting-the-statements/lesson.md) Connecting the statements | financial-statements | 3 | 1 | S27 |
| [021](../courses/financial-analysis/financial-metrics/profitability-and-margins/lesson.md) Profitability & margins | financial-metrics | 3 | 1 | S27 |
| [022](../courses/financial-analysis/financial-metrics/growth-metrics/lesson.md) Growth metrics | financial-metrics | 3 | 1 | S27 |
| [023](../courses/financial-analysis/financial-metrics/capital-efficiency/lesson.md) Capital efficiency | financial-metrics | 3 | 1 | S6, S9 |
| [024](../courses/financial-analysis/financial-metrics/debt-liquidity-and-free-cash-flow/lesson.md) Debt, liquidity & free cash flow | financial-metrics | 3 | 1 | S27 |
| [025](../courses/valuation/valuation-fundamentals/price-vs-value/lesson.md) Price vs. value | valuation-fundamentals | 3 | 1 | S2 |
| [026](../courses/valuation/valuation-fundamentals/market-cap-and-enterprise-value/lesson.md) Market cap & enterprise value | valuation-fundamentals | 3 | 1 | S10 |
| [027](../courses/valuation/valuation-fundamentals/time-value-of-money/lesson.md) Time value of money | valuation-fundamentals | 3 | 1 | S7 |
| [028](../courses/valuation/valuation-fundamentals/cost-of-capital/lesson.md) Cost of capital | valuation-fundamentals | 3 | 1 | S3 |
| [029](../courses/valuation/relative-valuation/price-to-earnings-ratio/lesson.md) Price-to-earnings ratio | relative-valuation | 3 | 1 | S10 |
| [030](../courses/valuation/relative-valuation/price-to-sales-and-price-to-book/lesson.md) Price-to-sales & price-to-book | relative-valuation | 3 | 1 | S10 |
| [031](../courses/valuation/relative-valuation/ev-ebitda-and-ev-revenue/lesson.md) EV/EBITDA & EV/Revenue | relative-valuation | 3 | 1 | S10 |
| [032](../courses/valuation/relative-valuation/comparable-company-analysis/lesson.md) Comparable company analysis | relative-valuation | 3 | 1 | S10 |
| [033](../courses/valuation/intrinsic-valuation/discounted-cash-flow/lesson.md) Discounted cash flow | intrinsic-valuation | 3 | 1 | S2 |
| [034](../courses/valuation/intrinsic-valuation/forecasting-cash-flows/lesson.md) Forecasting cash flows | intrinsic-valuation | 3 | 1 | S2, S11 |
| [035](../courses/valuation/intrinsic-valuation/terminal-value/lesson.md) Terminal value | intrinsic-valuation | 3 | 1 | S12 |
| [036](../courses/valuation/intrinsic-valuation/sensitivity-and-uncertainty/lesson.md) Sensitivity & uncertainty | intrinsic-valuation | 3 | 1 | S2 |
| [037](../courses/investment-research/qualitative-analysis/competitive-advantages/lesson.md) Competitive advantages | qualitative-analysis | 3 | 1 | S19 |
| [038](../courses/investment-research/qualitative-analysis/industry-analysis/lesson.md) Industry analysis | qualitative-analysis | 3 | 1 | S19, S25 |
| [039](../courses/investment-research/qualitative-analysis/management-and-governance/lesson.md) Management & governance | qualitative-analysis | 3 | 1 | S19, S26 |
| [040](../courses/investment-research/qualitative-analysis/macroeconomic-factors/lesson.md) Macroeconomic factors | qualitative-analysis | 3 | 1 | S5 |
| [041](../courses/investment-research/research-methodology/finding-reliable-information/lesson.md) Finding reliable information | research-methodology | 3 | 1 | S19 |
| [042](../courses/investment-research/research-methodology/reading-an-annual-report/lesson.md) Reading an annual report | research-methodology | 3 | 1 | S19 |
| [043](../courses/investment-research/research-methodology/identifying-financial-red-flags/lesson.md) Identifying financial red flags | research-methodology | 3 | 1 | S27 |
| [044](../courses/investment-research/research-methodology/behavioral-finance/lesson.md) Behavioral finance | research-methodology | 3 | 1 | S8 |
| [045](../courses/investment-research/building-an-investment-thesis/what-is-an-investment-thesis/lesson.md) What is an investment thesis? | building-an-investment-thesis | 3 | 1 | S19 |
| [046](../courses/investment-research/building-an-investment-thesis/bull-base-and-bear-scenarios/lesson.md) Bull, base & bear scenarios | building-an-investment-thesis | 3 | 1 | S2 |
| [047](../courses/investment-research/building-an-investment-thesis/challenging-your-assumptions/lesson.md) Challenging your assumptions | building-an-investment-thesis | 3 | 1 | S19 |
| [048](../courses/investment-research/building-an-investment-thesis/monitoring-your-research/lesson.md) Monitoring your research | building-an-investment-thesis | 3 | 1 | S19 |

Inventory units without a directly mapped target row: [015](../courses/financial-analysis/understanding-businesses/corporate-structure/lesson.md). Keep corporate consolidation as supporting material.

## Complete coverage matrix


### Investment Foundations

#### Module 1 — Understanding Investing (5 lessons)

| Target outcome | Coverage | Evidence | Phase | Editorial action |
|---|---|---|---|---|
| Saving vs Investing | Full | [001](../courses/foundations/understanding-investing/what-is-investing/lesson.md) | Beta | Retain. Separate liquidity needs, time horizon and risk of loss; existing saving/investing contrast is usable. |
| Inflation and Purchasing Power | Full | [004](../courses/foundations/understanding-investing/inflation/lesson.md) | Beta | Retain. Basket, nominal purchasing power and disinflation are exercised; specify the real-return convention. |
| Compound Interest | Full | [003](../courses/foundations/understanding-investing/compound-interest/lesson.md) | Beta | Retain. Simple vs compound base, two-year calculation and asymmetric losses. |
| Understanding Investment Returns | Partial | [001](../courses/foundations/understanding-investing/what-is-investing/lesson.md), [009](../courses/foundations/risk-and-portfolio-fundamentals/risk-and-return/lesson.md) | Beta | Expand 001. Holding-period return with payout and loss is present; add annualization and net vs gross boundaries. |
| Risk and Return | Full | [009](../courses/foundations/risk-and-portfolio-fundamentals/risk-and-return/lesson.md) | Beta | Improve. Equal expected value with different outcome ranges is demonstrated; distinguish expected and realized return. |

#### Module 2 — Understanding Financial Markets (7 lessons)

| Target outcome | Coverage | Evidence | Phase | Editorial action |
|---|---|---|---|---|
| What Is the Stock Market? | Full | [002](../courses/foundations/understanding-investing/financial-markets/lesson.md) | Beta | Improve. Primary vs secondary issuance, market participants and bid/ask exercise. |
| How Stock Exchanges Work | Partial | [002](../courses/foundations/understanding-investing/financial-markets/lesson.md) | Beta | Expand 002. Order routing and quotes exist; add exchange vs other venues and execution vs settlement. |
| Why Companies Go Public | Partial | [002](../courses/foundations/understanding-investing/financial-markets/lesson.md), [005](../courses/foundations/investment-assets/stocks/lesson.md) | Later | Expand 002. Issuer receives issue proceeds; add financing vs shareholder exits, dilution and ongoing disclosure. |
| Supply and Demand | Missing | — | Later | Create or merge. No worked supply/demand or equilibrium mechanism; fold into the price-formation lesson. |
| Why Stock Prices Rise and Fall | Partial | [002](../courses/foundations/understanding-investing/financial-markets/lesson.md), [009](../courses/foundations/risk-and-portfolio-fundamentals/risk-and-return/lesson.md), [040](../courses/investment-research/qualitative-analysis/macroeconomic-factors/lesson.md) | Beta | Expand 002. Quotes and economic drivers appear separately; connect buyers/sellers, new information and expectations. |
| Understanding Stock Market Indices | Partial | [007](../courses/foundations/investment-assets/etfs-and-index-funds/lesson.md) | Beta | Expand 007. Index defined as rule-based list; add weights, rebalancing and price vs total-return index. |
| Market Cycles and Volatility | Partial | [009](../courses/foundations/risk-and-portfolio-fundamentals/risk-and-return/lesson.md), [040](../courses/investment-research/qualitative-analysis/macroeconomic-factors/lesson.md) | Later | Improve. Volatility appears; distinguish day-to-day dispersion, market cycles and the business cycle. |

#### Module 3 — Investment Assets (7 lessons)

| Target outcome | Coverage | Evidence | Phase | Editorial action |
|---|---|---|---|---|
| What Is a Stock? | Full | [005](../courses/foundations/investment-assets/stocks/lesson.md) | Beta | Improve. Residual ownership, dividends and dilution example; add a stock-specific citation. |
| What Is a Bond? | Full | [006](../courses/foundations/investment-assets/bonds/lesson.md) | Beta | Improve. Coupon, face value, trade price and dated cash flows; add dedicated bond source. |
| What Is an ETF? | Full | [007](../courses/foundations/investment-assets/etfs-and-index-funds/lesson.md) | Beta | Improve. Exchange trading, active vs indexed and tracking differences. |
| Mutual Funds and Index Funds | Partial | [007](../courses/foundations/investment-assets/etfs-and-index-funds/lesson.md), [008](../courses/foundations/investment-assets/understanding-asset-classes/lesson.md) | Beta | Expand 007. Fund wrapper vs strategy present; compare mutual fund NAV pricing and ETF intraday trading. |
| Real Estate and REITs | Missing | — | Later | Create. No treatment of equity vs mortgage REITs, property cash flows or why FFO differs from cash. |
| Commodities | Missing | — | Later | Create. No direct vs futures-based exposure, roll effects or product risk. |
| Cash and Money Market Instruments | Partial | [008](../courses/foundations/investment-assets/understanding-asset-classes/lesson.md) | Beta | Expand 008. Cash equivalents named; distinguish deposits, bills and money market funds with jurisdiction. |

#### Module 4 — Risk & Portfolio Fundamentals (7 lessons)

| Target outcome | Coverage | Evidence | Phase | Editorial action |
|---|---|---|---|---|
| Understanding Investment Risk | Duplicate | [009](../courses/foundations/risk-and-portfolio-fundamentals/risk-and-return/lesson.md), [010](../courses/foundations/risk-and-portfolio-fundamentals/diversification/lesson.md) | Beta | Merge into 009. The roadmap repeats the risk/return outcome; cover volatility, permanent loss, liquidity and concentration once. |
| Diversification | Full | [010](../courses/foundations/risk-and-portfolio-fundamentals/diversification/lesson.md) | Beta | Improve. Two-holding independent/shared-loss example; add common exposures and limits. |
| Correlation | Partial | [010](../courses/foundations/risk-and-portfolio-fundamentals/diversification/lesson.md) | Beta | Expand 010. Co-movement is qualitative; add signed correlation and regime dependence without false precision. |
| Asset Allocation | Partial | [011](../courses/foundations/risk-and-portfolio-fundamentals/portfolio-fundamentals/lesson.md), [008](../courses/foundations/investment-assets/understanding-asset-classes/lesson.md) | Beta | Expand 011. Weights and drift present; add asset-class targets, rebalancing and constraints without prescribing an allocation. |
| Investment Time Horizon | Partial | [001](../courses/foundations/understanding-investing/what-is-investing/lesson.md), [009](../courses/foundations/risk-and-portfolio-fundamentals/risk-and-return/lesson.md) | Beta | Expand 009. Saving/investing and uncertainty imply time horizon; teach it explicitly with a dated fictional spending need. |
| Investment Fees and Their Impact | Partial | [012](../courses/foundations/risk-and-portfolio-fundamentals/fees-taxes-and-investor-protection/lesson.md) | Beta | Expand 012. One-off sale fee example; add recurring expense ratios, compounding and gross/net comparison. |
| Understanding Portfolio Performance | Partial | [001](../courses/foundations/understanding-investing/what-is-investing/lesson.md), [011](../courses/foundations/risk-and-portfolio-fundamentals/portfolio-fundamentals/lesson.md) | Later | Expand 011. Weights and holding returns exist; add cash flows, benchmarks and time/money-weighted conventions. |


### Financial Analysis

#### Module 1 — Understanding Businesses (6 lessons)

| Target outcome | Coverage | Evidence | Phase | Editorial action |
|---|---|---|---|---|
| How Businesses Make Money | Duplicate | [013](../courses/financial-analysis/understanding-businesses/business-models/lesson.md), [014](../courses/financial-analysis/understanding-businesses/revenue-and-cost-structure/lesson.md) | Beta | Merge into 013. Who pays and why, price/volume and delivery economics overlap the Business Models outcome. |
| Revenue and Cost Structures | Full | [014](../courses/financial-analysis/understanding-businesses/revenue-and-cost-structure/lesson.md) | Beta | Improve. Price × volume, variable vs fixed costs and capacity assumption; source cost behavior separately. |
| Understanding Profit Margins | Full | [021](../courses/financial-analysis/financial-metrics/profitability-and-margins/lesson.md), [017](../courses/financial-analysis/financial-statements/income-statement/lesson.md) | Beta | Improve. Gross and operating margin worked; give net margin its own calculation and interpretation. |
| Business Models | Full | [013](../courses/financial-analysis/understanding-businesses/business-models/lesson.md) | Later | Expand. Repair vs subscription comparison; add business mix and model-specific risks. |
| Business Segments and Revenue Sources | Partial | [013](../courses/financial-analysis/understanding-businesses/business-models/lesson.md), [041](../courses/investment-research/research-methodology/finding-reliable-information/lesson.md) | Beta | Expand 013 and 042. Segments surface in a headline example; read reported segment vs product/geography and reconciliation. |
| Operating Leverage | Partial | [014](../courses/financial-analysis/understanding-businesses/revenue-and-cost-structure/lesson.md) | Beta | Expand 014. Workshop demonstrates the mechanism; explicitly define operating leverage and limits near zero profit. |

#### Module 2 — Financial Statements (7 lessons)

| Target outcome | Coverage | Evidence | Phase | Editorial action |
|---|---|---|---|---|
| Introduction to Financial Statements | Partial | [016](../courses/financial-analysis/understanding-businesses/financial-reports/lesson.md), [017](../courses/financial-analysis/financial-statements/income-statement/lesson.md), [018](../courses/financial-analysis/financial-statements/balance-sheet/lesson.md), [019](../courses/financial-analysis/financial-statements/cash-flow-statement/lesson.md) | Beta | Expand 016. Component lessons exist; construct a concise stock/flow orientation with one example. |
| The Income Statement | Full | [017](../courses/financial-analysis/financial-statements/income-statement/lesson.md) | Beta | Improve. Profit-period and unpaid-sale exercise; add a staged income statement and sign conventions. |
| The Balance Sheet | Full | [018](../courses/financial-analysis/financial-statements/balance-sheet/lesson.md) | Beta | Improve. Accounting equation, book equity and borrowing impact; contextualize working capital. |
| The Cash Flow Statement | Full | [019](../courses/financial-analysis/financial-statements/cash-flow-statement/lesson.md) | Beta | Improve. Opening-to-closing cash and activity groups; add direct/indirect CFO and framework caveats when useful. |
| How Financial Statements Connect | Full | [020](../courses/financial-analysis/financial-statements/connecting-the-statements/lesson.md) | Beta | Expand. Accrual sale and collection span the three reports; add capex/depreciation as a second shared case. |
| Accrual Accounting vs Cash Flow | Duplicate | [017](../courses/financial-analysis/financial-statements/income-statement/lesson.md), [019](../courses/financial-analysis/financial-statements/cash-flow-statement/lesson.md), [020](../courses/financial-analysis/financial-statements/connecting-the-statements/lesson.md) | Beta | Merge into 020. Accrual vs cash is already taught across three lessons; place recognition, working capital and reconciliation together. |
| Understanding Annual Reports | Full | [016](../courses/financial-analysis/understanding-businesses/financial-reports/lesson.md), [042](../courses/investment-research/research-methodology/reading-an-annual-report/lesson.md) | Beta | Improve 016. General report anatomy precedes the applied US 10-K walkthrough. |

#### Module 3 — Financial Metrics (8 lessons)

| Target outcome | Coverage | Evidence | Phase | Editorial action |
|---|---|---|---|---|
| Revenue and Earnings Growth | Partial | [022](../courses/financial-analysis/financial-metrics/growth-metrics/lesson.md) | Later | Expand 022. Comparable revenue growth and denominator issues; add earnings, CAGR, period alignment and base effects. |
| EPS and Share Dilution | Partial | [005](../courses/foundations/investment-assets/stocks/lesson.md), [029](../courses/valuation/relative-valuation/price-to-earnings-ratio/lesson.md) | Beta | Create focused lesson. Ownership dilution and EPS denominator appear separately; add basic/diluted EPS and weighted-average shares. |
| EBIT and EBITDA | Partial | [017](../courses/financial-analysis/financial-statements/income-statement/lesson.md), [031](../courses/valuation/relative-valuation/ev-ebitda-and-ev-revenue/lesson.md) | Beta | Expand 031 or metrics bridge. EBITDA expansion is present; add net-income reconciliation and operating-income distinction. |
| Free Cash Flow | Full | [024](../courses/financial-analysis/financial-metrics/debt-liquidity-and-free-cash-flow/lesson.md), [034](../courses/valuation/intrinsic-valuation/forecasting-cash-flows/lesson.md) | Beta | Expand 024. CFO minus capex convention and cash proxy limits; contrast operating cash flow, FCF and FCFF. |
| ROE, ROA and ROIC | Partial | [023](../courses/financial-analysis/financial-metrics/capital-efficiency/lesson.md) | Beta | Expand 023. ROIC only is worked; add comparable ROA and ROE with numerator/denominator and leverage effects. |
| Debt and Leverage | Partial | [024](../courses/financial-analysis/financial-metrics/debt-liquidity-and-free-cash-flow/lesson.md), [018](../courses/financial-analysis/financial-statements/balance-sheet/lesson.md) | Beta | Expand 024. Borrowing/payment timing present; teach maturities, leverage ratios and coverage. |
| Liquidity and Solvency | Partial | [024](../courses/financial-analysis/financial-metrics/debt-liquidity-and-free-cash-flow/lesson.md), [018](../courses/financial-analysis/financial-statements/balance-sheet/lesson.md) | Later | Expand 024. Liquidity noted; distinguish near-term liquidity from solvency and add ratios with sector caveats. |
| Financial Statement Red Flags | Full | [043](../courses/investment-research/research-methodology/identifying-financial-red-flags/lesson.md), [020](../courses/financial-analysis/financial-statements/connecting-the-statements/lesson.md) | Beta | Improve 043. Profit–cash divergence example is credible; extend to definitions, restatements and evidence before inference. |


### Valuation

#### Module 1 — Valuation Fundamentals (6 lessons)

| Target outcome | Coverage | Evidence | Phase | Editorial action |
|---|---|---|---|---|
| Price vs Value | Full | [025](../courses/valuation/valuation-fundamentals/price-vs-value/lesson.md) | Beta | Improve. Observed price and two conditional estimates; add a direct source on price vs value. |
| Market Capitalization | Full | [026](../courses/valuation/valuation-fundamentals/market-cap-and-enterprise-value/lesson.md) | Beta | Merge with EV. Price × outstanding shares with explicit equity value. |
| Enterprise Value | Full | [026](../courses/valuation/valuation-fundamentals/market-cap-and-enterprise-value/lesson.md) | Beta | Merge with market cap. Worked EV bridge; add minority interests, preferred stock, lease and cash conventions where material. |
| Intrinsic Value | Duplicate | [025](../courses/valuation/valuation-fundamentals/price-vs-value/lesson.md), [033](../courses/valuation/intrinsic-valuation/discounted-cash-flow/lesson.md) | Beta | Merge into 025. Intrinsic value already introduced through assumption-dependent estimates and implemented by DCF. |
| Time Value of Money | Full | [027](../courses/valuation/valuation-fundamentals/time-value-of-money/lesson.md), [003](../courses/foundations/understanding-investing/compound-interest/lesson.md) | Beta | Improve 027. Worked present value and timing; teach valuation discounting after compounding, with consistent periods. |
| Expectations and Valuation | Partial | [025](../courses/valuation/valuation-fundamentals/price-vs-value/lesson.md), [034](../courses/valuation/intrinsic-valuation/forecasting-cash-flows/lesson.md) | Later | Expand 025. Assumptions are compared; no implied expectations or reverse exercise. |

#### Module 2 — Relative Valuation (7 lessons)

| Target outcome | Coverage | Evidence | Phase | Editorial action |
|---|---|---|---|---|
| The P/E Ratio | Full | [029](../courses/valuation/relative-valuation/price-to-earnings-ratio/lesson.md) | Beta | Improve. Worked P/E and unusual items; add negative EPS, TTM vs forward distinction and date matching. |
| The P/S Ratio | Full | [030](../courses/valuation/relative-valuation/price-to-sales-and-price-to-book/lesson.md) | Later | Keep with P/B. Sales denominator, example and comparability caveat. |
| The P/B Ratio | Full | [030](../courses/valuation/relative-valuation/price-to-sales-and-price-to-book/lesson.md) | Later | Keep with P/S. Book denominator and software/manufacturing caveat; extend negative equity and sector use. |
| EV/EBITDA | Full | [031](../courses/valuation/relative-valuation/ev-ebitda-and-ev-revenue/lesson.md) | Beta | Improve. Worked EV/EBITDA and capex caveat; source reconciliation and consistent debt/lease treatment. |
| Free Cash Flow Yield | Missing | — | Later | Create or merge. No worked FCF yield or matching equity/enterprise numerator and denominator convention. |
| Comparable Company Analysis | Full | [032](../courses/valuation/relative-valuation/comparable-company-analysis/lesson.md), [038](../courses/investment-research/qualitative-analysis/industry-analysis/lesson.md) | Beta | Improve. Peer median and differences in growth/risk/margins; add one documented comparison workflow. |
| Limitations of Valuation Multiples | Duplicate | [029](../courses/valuation/relative-valuation/price-to-earnings-ratio/lesson.md), [030](../courses/valuation/relative-valuation/price-to-sales-and-price-to-book/lesson.md), [031](../courses/valuation/relative-valuation/ev-ebitda-and-ev-revenue/lesson.md), [032](../courses/valuation/relative-valuation/comparable-company-analysis/lesson.md) | Beta | Merge into 032. Limitations scattered across matching denominators, reporting periods, sectors and atypical peers. |

#### Module 3 — Intrinsic Valuation (8 lessons)

| Target outcome | Coverage | Evidence | Phase | Editorial action |
|---|---|---|---|---|
| Discounted Cash Flow | Full | [033](../courses/valuation/intrinsic-valuation/discounted-cash-flow/lesson.md) | Beta | Expand. Discounted two-year cash flows are worked; add an equity bridge and explicitly fictional capstone inputs. |
| Forecasting Cash Flows | Full | [034](../courses/valuation/intrinsic-valuation/forecasting-cash-flows/lesson.md) | Later | Expand. Driver forecast and reinvestment example; transition from proxy to FCFF, and model timing. |
| Understanding Discount Rates | Partial | [027](../courses/valuation/valuation-fundamentals/time-value-of-money/lesson.md), [028](../courses/valuation/valuation-fundamentals/cost-of-capital/lesson.md), [033](../courses/valuation/intrinsic-valuation/discounted-cash-flow/lesson.md), [036](../courses/valuation/intrinsic-valuation/sensitivity-and-uncertainty/lesson.md) | Beta | Expand 033. Rate use and matching are present; explain opportunity cost, nominal/real and risk/currency consistency. |
| Understanding WACC | Full | [028](../courses/valuation/valuation-fundamentals/cost-of-capital/lesson.md) | Later | Retain. Weighted after-tax debt and equity rate worked; add market weights and applicability. |
| Terminal Value | Full | [035](../courses/valuation/intrinsic-valuation/terminal-value/lesson.md) | Later | Improve. Perpetuity at forecast end, discounted back, g below r; add terminal share and plausibility. |
| Sensitivity and Scenario Analysis | Full | [036](../courses/valuation/intrinsic-valuation/sensitivity-and-uncertainty/lesson.md), [046](../courses/investment-research/building-an-investment-thesis/bull-base-and-bear-scenarios/lesson.md) | Later | Improve 036. Single-parameter sensitivity and coherent cases differ; link a separate thesis scenario exercise. |
| Margin of Safety | Missing | — | Later | Create or merge. No explicit margin-of-safety concept; qualify as assumption buffer rather than a buy rule. |
| Limitations of Intrinsic Valuation | Duplicate | [033](../courses/valuation/intrinsic-valuation/discounted-cash-flow/lesson.md), [035](../courses/valuation/intrinsic-valuation/terminal-value/lesson.md), [036](../courses/valuation/intrinsic-valuation/sensitivity-and-uncertainty/lesson.md) | Beta | Merge into 033 and 036. Rate, terminal and forecast uncertainty already taught; gather limits at interpretation point. |


### Investment Research

#### Module 1 — Economic Analysis (7 lessons)

| Target outcome | Coverage | Evidence | Phase | Editorial action |
|---|---|---|---|---|
| Introduction to Macroeconomics | Partial | [040](../courses/investment-research/qualitative-analysis/macroeconomic-factors/lesson.md) | Beta | Expand 040. Firm sensitivity to rates/currency exists; add macro variables, transmission and data conventions. |
| Understanding GDP | Missing | — | Beta | Create. No GDP definition or real/nominal, growth frequency and comparison worked example. |
| Inflation and Monetary Policy | Partial | [004](../courses/foundations/understanding-investing/inflation/lesson.md), [040](../courses/investment-research/qualitative-analysis/macroeconomic-factors/lesson.md) | Beta | Expand 040 then deepen. Inflation and rate exposure separately present; add channels and policy lags without mechanical predictions. |
| Central Banks and Interest Rates | Partial | [040](../courses/investment-research/qualitative-analysis/macroeconomic-factors/lesson.md) | Later | Expand. Refinancing math only; add central bank objectives, policy vs market rates and jurisdiction. |
| Employment and Consumer Spending | Missing | — | Later | Create. Employment, labor-force denominator and consumption linkage absent. |
| Economic Cycles | Missing | — | Later | Create or merge. No business-cycle phases or limits of dating cycles; coordinate with market cycles. |
| How the Economy Affects Businesses | Full | [040](../courses/investment-research/qualitative-analysis/macroeconomic-factors/lesson.md) | Beta | Improve. Floating vs fixed debt exposure example; add demand/input costs and applied Economy use. |

#### Module 2 — Industry Analysis (7 lessons)

| Target outcome | Coverage | Evidence | Phase | Editorial action |
|---|---|---|---|---|
| Sectors vs Industries | Partial | [038](../courses/investment-research/qualitative-analysis/industry-analysis/lesson.md) | Beta | Expand 038. Industry peer analysis exists; explicitly distinguish sector, industry and issuer classifications. |
| Understanding Industry Value Chains | Missing | — | Later | Create. No staged inputs, distribution and capture of value; draft industry profiles are separate and unpublished. |
| Industry Life Cycles | Missing | — | Later | Create or merge. No worked industry lifecycle or treatment of uncertain boundaries. |
| Competitive Forces | Partial | [038](../courses/investment-research/qualitative-analysis/industry-analysis/lesson.md) | Beta | Expand 038. HBS Five Forces cited; prose and quiz mostly test temporary shortage vs company-specific effects. |
| Barriers to Entry | Partial | [037](../courses/investment-research/qualitative-analysis/competitive-advantages/lesson.md), [038](../courses/investment-research/qualitative-analysis/industry-analysis/lesson.md) | Later | Expand 037. Switching costs and rivalry touched; separate firm moat from industry-level entry barriers. |
| Cyclical vs Defensive Industries | Missing | — | Later | Create or merge. No explicit cyclical vs defensive comparison or exceptions. |
| Industry-Specific Financial Metrics | Missing | — | Later | Create. No comparable cross-industry metric exercise; available industry profiles are drafts. |

#### Module 3 — Qualitative Analysis (7 lessons)

| Target outcome | Coverage | Evidence | Phase | Editorial action |
|---|---|---|---|---|
| Understanding a Company's Business Model | Duplicate | [013](../courses/financial-analysis/understanding-businesses/business-models/lesson.md), [037](../courses/investment-research/qualitative-analysis/competitive-advantages/lesson.md) | Beta | Merge into 013. Business model mechanics are in Financial Analysis; Research should apply them to Item 1. |
| Competitive Advantages and Economic Moats | Full | [037](../courses/investment-research/qualitative-analysis/competitive-advantages/lesson.md) | Beta | Improve. Switching costs and rival discount explanation; extend with durability and evidence. |
| Management and Corporate Governance | Full | [039](../courses/investment-research/qualitative-analysis/management-and-governance/lesson.md) | Beta | Improve. Bonus incentives, board disclosures and comparison; distinguish governance from operating execution. |
| Growth Drivers | Partial | [013](../courses/financial-analysis/understanding-businesses/business-models/lesson.md), [022](../courses/financial-analysis/financial-metrics/growth-metrics/lesson.md), [034](../courses/valuation/intrinsic-valuation/forecasting-cash-flows/lesson.md) | Beta | Expand 013/022. Price-volume and model inputs present; add organic vs acquisition, retention and mix. |
| Business Risks and Dependencies | Partial | [037](../courses/investment-research/qualitative-analysis/competitive-advantages/lesson.md), [040](../courses/investment-research/qualitative-analysis/macroeconomic-factors/lesson.md), [042](../courses/investment-research/research-methodology/reading-an-annual-report/lesson.md), [043](../courses/investment-research/research-methodology/identifying-financial-red-flags/lesson.md) | Beta | Expand 042. Separate examples exist; add supplier/customer/funding concentrations and evidence check. |
| Geographic Exposure | Partial | [040](../courses/investment-research/qualitative-analysis/macroeconomic-factors/lesson.md) | Later | Expand. Currency is mentioned; teach geographic revenue, operations and FX exposure separately. |
| Evaluating Business Quality | Partial | [037](../courses/investment-research/qualitative-analysis/competitive-advantages/lesson.md), [039](../courses/investment-research/qualitative-analysis/management-and-governance/lesson.md), [043](../courses/investment-research/research-methodology/identifying-financial-red-flags/lesson.md) | Later | Create applied synthesis. Signals exist in isolation; synthesize durability, reinvestment and risks without ratings. |

#### Module 4 — Research Methodology (8 lessons)

| Target outcome | Coverage | Evidence | Phase | Editorial action |
|---|---|---|---|---|
| What Is Fundamental Analysis? | Missing | — | Beta | Create. No complete workflow from research question through filings, metrics, valuation and thesis. |
| Fundamental vs Technical Analysis | Missing | — | Later | Merge into method intro. No explicit contrast in objectives, data or methods; keep short and descriptive. |
| Top-Down vs Bottom-Up Analysis | Missing | — | Beta | Include in method intro. No explicit ordering or example of switching between macro-to-company and company-to-industry. |
| How to Read a Form 10-K | Full | [042](../courses/investment-research/research-methodology/reading-an-annual-report/lesson.md), [016](../courses/financial-analysis/understanding-businesses/financial-reports/lesson.md) | Beta | Expand 042. Applied issuer/period check, receivables and risk comparison; add EDGAR Items 1/1A/7/8 and amendments. |
| Finding Reliable Financial Information | Full | [041](../courses/investment-research/research-methodology/finding-reliable-information/lesson.md) | Beta | Improve. Primary filing vs headline and discrepant scopes; add source provenance and retrieval timestamp. |
| Comparing Companies | Duplicate | [032](../courses/valuation/relative-valuation/comparable-company-analysis/lesson.md), [038](../courses/investment-research/qualitative-analysis/industry-analysis/lesson.md) | Beta | Merge into 032. Peer selection and period consistency already taught; apply the same comparison to operating metrics. |
| Cognitive Biases in Investing | Partial | [044](../courses/investment-research/research-methodology/behavioral-finance/lesson.md), [047](../courses/investment-research/building-an-investment-thesis/challenging-your-assumptions/lesson.md) | Beta | Expand 044. Confirmation bias and rival explanations; add anchoring, hindsight and concrete mitigations. |
| Distinguishing Facts from Assumptions | Partial | [041](../courses/investment-research/research-methodology/finding-reliable-information/lesson.md), [045](../courses/investment-research/building-an-investment-thesis/what-is-an-investment-thesis/lesson.md), [047](../courses/investment-research/building-an-investment-thesis/challenging-your-assumptions/lesson.md) | Beta | Expand 041/045. Examples imply the split; require labeled observations, assumptions and interpretations. |

#### Module 5 — Investment Thesis (7 lessons)

| Target outcome | Coverage | Evidence | Phase | Editorial action |
|---|---|---|---|---|
| What Is an Investment Thesis? | Full | [045](../courses/investment-research/building-an-investment-thesis/what-is-an-investment-thesis/lesson.md) | Beta | Improve. Fictional retention thesis with measurable outcome; add minimal evidence log. |
| Building a Research Hypothesis | Duplicate | [045](../courses/investment-research/building-an-investment-thesis/what-is-an-investment-thesis/lesson.md), [047](../courses/investment-research/building-an-investment-thesis/challenging-your-assumptions/lesson.md) | Beta | Merge into 045. The testable thesis and alternative predictions are one workflow; teach the hypothesis first. |
| Supporting Evidence and Arguments | Partial | [041](../courses/investment-research/research-methodology/finding-reliable-information/lesson.md), [045](../courses/investment-research/building-an-investment-thesis/what-is-an-investment-thesis/lesson.md), [047](../courses/investment-research/building-an-investment-thesis/challenging-your-assumptions/lesson.md) | Beta | Expand 045. Evidence exists in examples; add claim-to-filing mapping, source date and conflicting evidence. |
| Risks and Counterarguments | Partial | [046](../courses/investment-research/building-an-investment-thesis/bull-base-and-bear-scenarios/lesson.md), [047](../courses/investment-research/building-an-investment-thesis/challenging-your-assumptions/lesson.md) | Beta | Expand 047. Alternative demand case and downside assumptions; quantify triggers without price targets. |
| Identifying Invalidating Conditions | Partial | [045](../courses/investment-research/building-an-investment-thesis/what-is-an-investment-thesis/lesson.md), [047](../courses/investment-research/building-an-investment-thesis/challenging-your-assumptions/lesson.md), [048](../courses/investment-research/building-an-investment-thesis/monitoring-your-research/lesson.md) | Beta | Expand 045/047. Disconfirmation is implied; state observable thresholds and time windows ex ante. |
| Monitoring and Updating a Thesis | Full | [048](../courses/investment-research/building-an-investment-thesis/monitoring-your-research/lesson.md) | Beta | Improve. Dated tests, expected evidence and revisions; record why an assumption changed. |
| Documenting Your Reasoning | Duplicate | [045](../courses/investment-research/building-an-investment-thesis/what-is-an-investment-thesis/lesson.md), [048](../courses/investment-research/building-an-investment-thesis/monitoring-your-research/lesson.md) | Beta | Merge into 048. The research log already models dated documentation; give the capstone an auditable record. |


## Source ledger

Each row records the reopening result and the limits of what the source supports. The general rights decisions above apply to all rows. Historical accessed dates in the Studio files were preserved.

| Source | Used by | Status and scope |
|---|---|---|
| S1 [Consumer Price Index for All Urban Consumers: All Items in U.S. City Average](https://fred.stlouisfed.org/series/CPIAUCSL) | 004 | Verified CPI-U series, producer, seasonal adjustment and frequency. Cite BLS and apply series-specific terms. |
| S2 [Principles of Finance 2e, §11.3](https://openstax.org/books/principles-finance-2e/pages/11-3-discounted-cash-flow-dcf-model) | 025, 033, 034, 036, 046 | Direct discounting support. Partial for sensitivity, scenario design and research uncertainty. |
| S3 [Principles of Finance 2e, §17.3](https://openstax.org/books/principles-finance-2e/pages/17-3-calculating-the-weighted-average-cost-of-capital) | 028 | Direct WACC method support for 028. Verify weights and post-tax assumptions in the example. |
| S4 [Principles of Finance — 1.5 Markets and Participants](https://openstax.org/books/principles-finance/pages/1-5-markets-and-participants) | 002 | Direct primary/secondary markets and participant context for 002. |
| S5 [Principles of Finance, Chapter 3 Summary](https://openstax.org/books/principles-finance/pages/3-summary) | 040 | General macro context. Add primary sources for transmission, specific indicators and issuer-level sensitivity. |
| S6 [Principles of Finance, Chapter 6 Summary](https://openstax.org/books/principles-finance/pages/6-summary) | 023 | High-level ratio context only. Pair with pinpoint ROIC method and specific numerator/denominator guidance. |
| S7 [Principles of Finance, §7.2](https://openstax.org/books/principles-finance/pages/7-2-time-value-of-money-tvm-basics) | 003, 027 | Direct time value and compounding. Verify rate/frequency boundaries in the teaching example. |
| S8 [Psychology 2e, §7.3 Problem Solving](https://openstax.org/books/psychology-2e/pages/7-3-problem-solving) | 044 | Confirmation bias definition for 044. Does not verify every investing-specific claim or intervention. |
| S9 [Variables used in Data Set](https://pages.stern.nyu.edu/~adamodar/New_Home_Page/datafile/variable.htm) | 023 | ROIC/return-on-capital definitions. Confirm tax and operating-capital scope and averaging convention. |
| S10 [Financial Measures and Ratios](https://pages.stern.nyu.edu/~adamodar/New_Home_Page/definitions.html) | 026, 029, 030, 031, 032 | Useful for measure definitions. Pin exact formula section and confirm comparison convention per claim. |
| S11 [Cash Flows](https://pages.stern.nyu.edu/~adamodar/New_Home_Page/littlebook/cashflows.htm) | 034 | FCFF treatment supports 034. Do not equate issuer CFO-minus-capex with FCFF. |
| S12 [Estimating Terminal Value](https://pages.stern.nyu.edu/~adamodar/New_Home_Page/valquestions/termvalapproaches.htm) | 035 | Supports stable growth terminal value and assumptions. Check timing, units and rate greater than growth. |
| S13 [Comprendre les obligations avant d’investir](https://www.amf-france.org/sites/institutionnel/files/pdf/59281/fr/Comprendre_les_obligations_avant_d%27investir.pdf?1667416770=#page=3) | 001 | Exact stored PDF inaccessible in this audit. Matching official AMF article available. Replace the brittle URL after verifying the pinpoint support. |
| S14 [What is inflation?](https://www.ecb.europa.eu/ecb-and-you/explainers/tell-me-more/html/what_is_inflation.en.html) | 004 | Direct explanation of baskets and consumer prices for 004. Keep US CPI and euro-area examples distinct. |
| S15 [IFRS 10 Consolidated Financial Statements](https://www.ifrs.org/issued-standards/list-of-standards/ifrs-10-consolidated-financial-statements/) | 015 | Official summary supports control/consolidation for 015. Cite paragraphs when making specific claims. Reference use only. |
| S16 [Introduction to Investing](https://www.investor.gov/introduction-investing) | 001, 008, 010, 011 | Gateway with saving, asset and diversification coverage. Replace generic locators by relevant subsections. |
| S17 [Updated Investor Bulletin: Exchange-Traded Funds](https://www.investor.gov/introduction-investing/general-resources/news-alerts/alerts-bulletins/investor-bulletins-24) | 007 | ETF structure and active/passive distinctions. Add mutual-fund and index construction references. |
| S18 [Mutual Fund and ETF Fees and Expenses](https://www.investor.gov/introduction-investing/general-resources/news-alerts/alerts-bulletins/investor-bulletins/mutual-fund-and-etf-fees-and-expenses-investor-bulletin) | 012 | Direct support for fund expenses in 012. Keep transaction fees and recurring charges distinct. |
| S19 [How to Read a 10-K](https://www.investor.gov/introduction-investing/getting-started/researching-investments/how-read-10-k) | 013, 016, 037, 038, 039, 041, 042, 045, 047, 048 | Direct locator for filing anatomy. Partial for business, peer and thesis methods. Add issuer and method-specific evidence. |
| S20 [Bid Price/Ask Price](https://www.investor.gov/introduction-investing/investing-basics/glossary/ask-price) | 002 | Direct bid/ask definitions for 002. Recalculate the spread from the fictional inputs. |
| S21 [Compound Interest](https://www.investor.gov/introduction-investing/investing-basics/glossary/compound-interest) | 003 | Direct definition of compounding for 003. Distinguish the definition from Sapio’s loss and timing examples. |
| S22 [Executing an Order](https://www.investor.gov/introduction-investing/investing-basics/how-stock-markets-work/executing-order) | 002 | Direct support for broker routing and execution differences in 002. Add an exact settlement reference separately. |
| S23 [What is Risk?](https://www.investor.gov/introduction-investing/investing-basics/what-risk) | 001, 005, 006, 009 | Direct on investing risks in 001/009, partial for instrument mechanics in 005/006. |
| S24 [Topic no. 409, Capital Gains and Losses](https://www.irs.gov/taxtopics/tc409) | 012 | US federal capital gains/losses. Keep the scope dated and avoid inferring a universal rate. |
| S25 [The Five Forces](https://www.isc.hbs.edu/strategy/business-strategy/Pages/the-five-forces.aspx) | 038 | Primary framework for industry structure. Insufficient for industry life cycles or proving a moat. Reference only. |
| S26 [G20/OECD Principles of Corporate Governance 2023](https://www.oecd.org/en/publications/g20-oecd-principles-of-corporate-governance-2023_ed750b30-en/full-report/component-8.html) | 039 | Board oversight framework supports part of 039. Pair with primary proxy/compensation examples when used. |
| S27 [Beginners’ Guide to Financial Statements](https://www.sec.gov/about/reports-publications/beginners-guide-financial-statements) | 014, 017, 018, 019, 020, 021, 022, 024, 043 | Direct core statement concepts, partial for advanced calculations, cost behavior and issuer-specific metrics. |
| S28 [What SIPC Protects](https://www.sipc.org/for-investors/what-sipc-protects) | 012 | Direct distinction between eligible brokerage custody claims and market losses. US-specific and reference only. |

### Calculation spot checks

- 003: 1,000 × 1.05² = 1,102.50. A 10% fall followed by a 10% rise ends at 99% of the starting balance.
- 023: 30 ÷ 200 = 15%, while 30 ÷ 250 = 12%. The denominator convention changes the result.
- 028: 0.6 × 10% + 0.4 × 5% = 8% with debt cost already after tax.
- 033: 110 ÷ 1.1 + 121 ÷ 1.1² = 200. 035: 11 ÷ (7% − 2%) = 220 at the forecast boundary, before discounting to present value.
