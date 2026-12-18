# US Economic Data Foundation

Spring Boot reads the pinned OECD KEI series through a small SDMX adapter. It validates downloads, applies series-level permissions, and stores the results in PostgreSQL. The read-only Economy API uses PostgreSQL. There are no provider calls during API reads. Research navigation and Sapio AI have no Economy data integration in this milestone.

## Registry and storage

Flyway V22 creates the economy schema and seeds unverified rights. V23 records the US series review as registry revision 2. Add or correct definitions with a new migration. A stable series ID identifies the same methodology across compatible provider versions. Give a materially different definition a new indicator/series identity. The OECD source for all three is `OECD.SDD.STES,DSD_KEI@DF_KEI`, pinned at `4.0`.

| ID | Exact key | Interpretation |
|---|---|---|
| `real_gdp_growth` | `USA.Q.B1GQ_Q.GR._T.Y.G1` | Calendar and seasonally adjusted real quarterly growth, non-annualized |
| `headline_inflation` | `USA.M.CP.GR._Z._Z.GY` | Monthly US all-items CPI-U year-over-year percent change |
| `unemployment_rate` | `USA.M.UNEMP.PT_LF._T.Y._Z` | Adjusted civilian unemployment rate as a percent of the civilian labor force |

Observations are keyed by series and reference-period start. The API reports inclusive period ends. PostgreSQL uses `numeric(30,15)`, with no rounding during input validation. The adapter verifies dataset identity/version, exact series dimensions, frequency, period bounds, action, multiplier, duplicate periods, and supported flags and decimals. A missing row remains a gap. An explicit missing row has a null value and retains its flags. A zero is numeric. No publication date is inferred from the response date.

An unchanged row keeps its existing provenance. A revision archives the previous value, status, date and synchronization link before replacing the current observation. The sync run identifies the exact download and check time. This is a local revision trail. OECD historical vintages are deferred.

## Configuration

Start the backend using the existing Spring Boot commands and an isolated PostgreSQL URL when developing. Flyway applies V22 and V23 when enabled. The scheduler remains disabled by default. After V23, the three US keys are eligible for import and display under their recorded conditions. A fresh database returns definitions and `MISSING` until the first successful import. Unlicensed series remain `NOT_LICENSED`. The app has no runtime fixture toggle.

| Variable | Default | Purpose |
|---|---|---|
| `SAPIO_ECONOMY_SYNC_ENABLED` | `false` | Enable scheduled checks and the check at startup |
| `SAPIO_ECONOMY_INITIAL_IMPORT` | `false` | Permit a first backfill after all relevant approvals |
| `SAPIO_ECONOMY_SYNC_INTERVAL` | `PT24H` | Delay between checks |
| `SAPIO_ECONOMY_INITIAL_DELAY` | `PT10S` | Delay before the first check |
| `SAPIO_ECONOMY_HISTORY_YEARS` | `5` | Initial window, up to 20 years |
| `SAPIO_ECONOMY_REVISION_MONTHS` | `24` | Incremental window, aligned to indicator frequency |
| `SAPIO_ECONOMY_STALE_AFTER` | `PT72H` | Maximum age of the last successful synchronization before numeric rows become stale |
| `SAPIO_ECONOMY_COMMERCIAL` | `true` | Require commercial approval. Set false only for a reviewed noncommercial deployment. |
| `SAPIO_ECONOMY_OECD_BASE_URL` | `https://sdmx.oecd.org/public/rest/v1` | Official HTTPS OECD SDMX v1 endpoint |
| `SAPIO_ECONOMY_OECD_CONNECT_TIMEOUT` | `PT5S` | Connection timeout |
| `SAPIO_ECONOMY_OECD_REQUEST_TIMEOUT` | `PT15S` | Request timeout, up to 30 seconds |

One PostgreSQL transaction per series coordinates the job across replicas with a shared advisory lock. The transaction spans the bounded provider request and writes. The scheduler checks a series at most once per hour even when invoked frequently, with nine configured series after V24 and up to two HTTP attempts per series. Transient transport failures and selected 5xx statuses receive at most one retry. A 429 or Retry-After response records a shared cooldown of at least one hour and skips remaining provider calls during that window. Invalid or empty responses preserve the last good rows. Overlapping windows capture revisions. Revisions outside the recent window require a reviewed backfill. The API freshness clock measures synchronization, while reference periods and provider flags let consumers judge publication lag. Logs show elapsed time, HTTP status, failure category, inserts, updates and missing periods.

## Activating a series

1. For a new or changed series, verify the published feed, original producer, applicable terms and any additional conditions for the exact key. Record evidence, date and attribution in a reviewed database change. The V23 reviewed US series can follow the existing opt-in procedure.
2. With the scheduler stopped, set the series `approved_feed_evidence` to the verified feed reference. Record decisions independently in `economic_series_right` using the relevant evidence and `verified_on`. Allowed-with-conditions decisions require both a conditions description and explicit `conditions_confirmed`. Missing, future-dated, unverified, prohibited or unacknowledged decisions remain closed. Update attribution and producer metadata if needed.
3. Approve `DEVELOPMENT_RETRIEVAL` and `STORAGE` before using the import job. A commercial deployment also needs `COMMERCIAL_USE`. Enable the scheduler and initial import on the approved environment, then inspect the sync run and registry. Public display may remain disabled while the private import is verified.
4. Approve `PUBLIC_DISPLAY` separately once the application satisfies the display and attribution terms. Visibility also requires storage approval and, in commercial mode, commercial approval. Review derived calculations independently. AI inference and retention remain disabled in practice because there is no AI read path.
5. For revocation, disable the job and update the decision to block further display or import. Review any obligation to delete retained observations, revision history and backups. Revocation does not automatically erase past records.

Neither migration seeds observations. V23 records an explicit review of only the three pinned US series. Unverified uses continue to fail closed.

## Read API

All endpoints inherit existing Spring Security authentication. Paths are relative to the backend.

| Endpoint | Result |
|---|---|
| `GET /api/economy/countries` | Supported countries and summarized availability |
| `GET /api/economy/countries/{countryCode}/overview` | Definitions and latest reported observation for each indicator that can be displayed |
| `GET /api/economy/countries/{countryCode}/indicators` | Definitions, methodology and availability |
| `GET /api/economy/countries/{countryCode}/indicators/{indicatorId}/observations` | Chronological observations with source and attribution |

Use `USA` as the country code. History takes optional ISO dates `from` and `to`, defaults to about five years ending today, and bounds the result by 240 monthly periods. Date filters include reference periods overlapping the requested dates. The API returns `AVAILABLE`, `STALE`, `MISSING`, `UNSUPPORTED`, `PROVIDER_UNAVAILABLE` or `NOT_LICENSED`. Clients can infer absent periods from the frequency and returned dates. No restricted value or retrieval metadata is returned for blocked observations.

The existing OECD growth series remove the immediate need for a calculator. Future deterministic calculations should consume compatible normalized series with provenance and a verified derived-calculation permission. The V24 additions and deferred candidates are documented below.

## US rights review — 18 December 2026

**Decision.** Registry revision 2 approves development retrieval, PostgreSQL persistence, public display, commercial use and derived calculations for the three exact US numeric series, all with conditions. Section 3 of the OECD Terms authorizes extraction, downloading, copying, adaptation, distribution, sharing and embedding, including commercial use, subject to additional restrictions and third-party rights. The OECD source records and the US agencies' published reuse terms support the decision. Individual written authorization is unnecessary for these uses under the published terms. AI inference and AI answer retention remain unverified and disabled. [OECD Terms, Section 3](https://www.oecd.org/en/about/terms-conditions.html)

| Exact KEI key | Producer and evidence | Additional restrictions checked |
|---|---|---|
| `USA.Q.B1GQ_Q.GR._T.Y.G1` | U.S. Bureau of Economic Analysis national accounts, presented as non-annualized quarter-over-quarter growth by OECD. The exact KEI v2 Source response has dataset-level metadata only. OECD's GDP methodology identifies BEA's US publication and explains the annualization difference. OECD's matching quarterly national-accounts series marks all 20 comparison observations free for publication. The 20 dates match KEI and values agree within 0.0000000005 percentage points. | BEA permits reuse of its published information unless otherwise specified and prohibits implying its endorsement. No exception was identified for the US GDP observations. [BEA reuse policy](https://www.bea.gov/help/faq/147) · [OECD GDP methodology](https://www.oecd.org/content/dam/oecd/en/data/methods/OECD-Quarterly-GDP-Growth-Methodology.pdf) |
| `USA.M.CP.GR._Z._Z.GY` | The exact KEI v2 Source names BLS CPI, all items, U.S. city average, unadjusted. OECD calculates the year-over-year change. | BLS numerical publications are public domain. Credit BLS and OECD. No exception was identified for these observations. [BLS reuse policy](https://www.bls.gov/opub/copyright-information.htm) |
| `USA.M.UNEMP.PT_LF._T.Y._Z` | The exact KEI v2 Source names BLS and refers to its Current Population Survey methodology. The key specifies total unemployment as a share of the labor force with adjustment `Y`. | BLS numerical publications are public domain. Credit BLS and OECD. No exception was identified for these observations. [BLS reuse policy](https://www.bls.gov/opub/copyright-information.htm) |

The approvals cover numeric statistics and derived work with the same attribution, series URL and access date. Carry credit and the attribution obligation forward where work is redistributed or sublicensed. Identify Sapio transformations, apply OECD API limits, avoid implied endorsement, and exclude logos and unrelated material. The Economy API supplies provider, producer, series link and original retrieval date for the future display surface. Scope stays limited to the exact US keys and version. The underlying data may be revised, and per-observation publication dates remain unavailable from KEI.

**Feed status.** On 18 December 2026, the public OECD Data Explorer listed KEI 4.0 and exposed developer queries. The official latest dataflow structure returned 4.0 as final, and all three pinned US keys responded. This supports current use via the documented public endpoint. The structure still carries `NonProductionDataflow=true`. No official explanation or durability commitment was identified. Keep version pinning, failure retention and periodic catalog checks. Treat the annotation as an operational uncertainty, and reassess if OECD withdraws the flow or publishes a restriction. [OECD Data Explorer](https://data-explorer.oecd.org/vis?df%5Bag%5D=OECD.SDD.STES&df%5Bid%5D=DSD_KEI%40DF_KEI&df%5Bvs%5D=4.0) · [Official latest structure](https://sdmx.oecd.org/public/rest/v1/dataflow/OECD.SDD.STES/DSD_KEI@DF_KEI/latest)

## Isolated live import — 18 December 2026

The existing Spring Boot scheduler used the official SDMX-CSV endpoint with a five-year window ending at the current reference period. Flyway V23 was applied to a disposable PostgreSQL 17/pgvector database. No provider data was seeded. The pinned QNA comparison is separate verification and is not an ingestion source. All 19 overlapping live KEI GDP observations also matched QNA to better than 0.0000000005 percentage points.

| Series | Imported rows | First and latest observations | Latest value | Periods absent in the requested window |
|---|---:|---|---:|---|
| Real GDP growth | 19 | 2022 Q1 to 2026 Q3 | 1.05371142286008% q/q | 2026 Q4 |
| Headline CPI inflation | 57 | January 2022 to November 2026 | 3.67701050838882% y/y | October 2025, October 2026, December 2026 |
| Unemployment rate | 58 | January 2022 to November 2026 | 4.0% | October 2025, December 2026 |

Authenticated HTTP requests verified country discovery, overview, definitions and all three histories. Responses supplied series attribution and actual retrieval timestamps, preserved gaps, and left publication dates null. Unauthenticated discovery returned HTTP 401. A repeated live fetch of the same windows produced zero inserts, updates or revision rows and preserved the observation checksum including provenance. The retry exercised the regular scheduler after aging only the isolated run's attempt time. The running database was untouched.

## Extended US indicator review — 18 December 2026

V24 adds registry revision 3 for six US numeric series. The existing GDP, headline CPI and unemployment keys, values and permissions remain intact. The same adapter checks the identity of every response using an ordered dimension list from the registry. Annual observations use calendar-year boundaries, and imports end at the latest completed year. The API adds `locallyRevised`, which means Sapio has stored an earlier version of this observation. Provider flags remain separate. Confidentiality flags other than public or unspecified reject the response.

| Group | Added indicator | Flow and version | Exact US key | Definition and source |
|---|---|---|---|---|
| Monetary policy and rates | 10-year Treasury yield | `OECD.SDD.STES,DSD_STES@DF_FINMARK,4.0` | `USA.M.IRLT.PA._Z._Z._Z._Z.N` | US Treasury constant maturity, published by the Federal Reserve Board. Monthly average of daily rates, in percent per annum. |
| Growth and activity | Industrial production growth | `OECD.SDD.STES,DSD_KEI@DF_KEI,4.0` | `USA.M.PRVM.GR.BTE.Y.GY` | Monthly year-over-year percent change in the adjusted Federal Reserve G.17 industrial aggregate, covering mining, manufacturing and utilities. |
| Prices and labour market | Manufacturing hourly earnings growth | `OECD.SDD.STES,DSD_KEI@DF_KEI,4.0` | `USA.M.H_EARN.GR.C.Y.GY` | BLS production and nonsupervisory manufacturing workers. Seasonally adjusted year-over-year growth in nominal gross hourly payroll earnings. |
| Public finances | General government gross debt | `OECD.GOV.GIP,DSD_GOV@DF_GOV_PF_YU,1.0` | `A.USA.GGD.PT_B1GQ.S13.YU.PF` | OECD SNA consolidated US financial-account measure, as a percentage of GDP. Includes covered debt liabilities such as US employment-related pension liabilities. |
| Public finances | General government fiscal balance | same | `A.USA.GNLB.PT_B1GQ.S13.YU.PF` | OECD SNA US general government revenue less expenditure, as a percentage of GDP. Negative values represent net borrowing. |
| Public finances | General government net interest spending | same | `A.USA.GGINTN.PT_B1GQ.S13.YU.PF` | OECD SNA US general government interest paid less interest received, as a percentage of GDP. |

The fiscal series cover general government rather than the federal budget alone. Their ratio methodology is kept as published. Distinct OECD debt definitions can produce different levels. The Financial Indicators Dashboard D4 series `A.USA.LES13_FD4.PT_B1GQ` is a verified alternative with different readings and is excluded from the registry. The API retains the existing category codes. For presentation, pair `PRICES` and `LABOR` under Prices and Labour Market, and use `ACTIVITY`, `MONETARY_POLICY` and `PUBLIC_FINANCES` for the other groups.

### Series-level permissions

Retrieval, storage, public display, commercial use and derived calculations are independently recorded as allowed with conditions for each V24 series. OECD Section 3 covers numeric extraction, copying, adaptation and commercial redistribution subject to upstream rights. The Federal Reserve Board publishes the H.15 and G.17 aggregates under its standard public-domain policy. The G.17 approval covers the Board's aggregate only. The underlying private surveys or raw inputs are outside this approval. The public finance indicators use OECD's published SNA aggregates, with US sourcing documented as the OECD National Accounts Statistics and underlying public US financial and general-government accounts. BEA and the Federal Reserve publish reuse terms for their respective public government statistics. The KEI earnings index matches all 21 overlapping readings from the separate OECD Hourly Earnings manufacturing index to within 0.000051 index points. Its country metadata names BLS and describes the covered payroll workers. BLS published statistics are public domain. Use exact series URLs and access dates, credit OECD and the credited producers, disclose derived transformations and propagate attribution. Preserve the existing process for revocation. AI inference and AI answer retention remain unverified. [OECD Terms, Section 3](https://www.oecd.org/en/about/terms-conditions.html) · [Federal Reserve reuse policy](https://www.federalreserve.gov/disclaimer.htm) · [H.15](https://www.federalreserve.gov/releases/h15/) · [G.17](https://www.federalreserve.gov/releases/g17/about.htm) · [OECD SNA sources annex](https://www.oecd.org/en/publications/government-at-a-glance-2025_0efd0bcd-en/full-report/reporting-systems-and-sources-of-countries-for-government-in-the-national-accounts-statistics_dfdc0d72.html) · [OECD debt methodology](https://www.oecd.org/en/publications/government-at-a-glance-2025_0efd0bcd-en/full-report/general-government-gross-debt_d52f12cd.html) · [BEA reuse policy](https://www.bea.gov/help/faq/147) · [BLS reuse policy](https://www.bls.gov/opub/copyright-information.htm)

### Candidates kept out of the import

| Candidate | Verified evidence and decision |
|---|---|
| Fed policy target | FINMARK 4.0 `USA.M.IRSTCI.PA._Z._Z._Z._Z.N` has monthly US immediate/interbank observations through November 2026. It cannot represent the Fed's policy target range. The Economic Outlook 120 policy-rate table uses the midpoint of the Fed's target range and combines historical values and projections. No exact historical monthly target-range API key was verified. |
| Two-year yield and 10Y–2Y spread | OECD reports chart the two-year yield, but the inspected FINMARK monthly US API subset contains no compatible two-year key. The 2026 Global Debt Report comparison uses LSEG inputs. No licensed, ongoing monthly two-year benchmark or compatible paired series was verified, so no spread is exposed. |
| Retail trade volume | KEI 4.0 `USA.M.TOVM.GR.G47.Y.GY` returned 56 normal adjusted monthly volume-growth readings from January 2022 through September 2026. Exact OECD referential metadata lacked a country-specific producer and deflator. Census's published survey is nominal and does not establish the OECD feed's volume transformation or its upstream terms. Leave all runtime rights unverified for this exact series. |
| Consumer confidence | KEI 4.0 `USA.M.CCICP.PB._Z.Y._Z` returned 59 normal monthly values from January 2022 through November 2026. OECD identifies the underlying University of Michigan Surveys of Consumers and describes its 1966-base sentiment index. Its agreement restricts redistribution. No downstream commercial permission was verified. |
| Business confidence | KEI 4.0 `USA.M.BCICP.PB.C.Y._Z` returned 59 normal monthly values from January 2022 through November 2026. OECD identifies ISM manufacturing PMI, converted from diffusion index to net balance as `2 × PMI − 100`. The neutral point for this transformation is zero. ISM's terms restrict republication and derivative charts. No downstream permission was verified. |
| PCE inflation | The official BEA PCE price index exists. No exactly equivalent historical US PCE inflation key was verified in the reviewed OECD feeds. CPI differs from PCE and cannot be used to calculate deviation from the Federal Reserve's PCE-based 2% objective. |
| Economy-wide wages | OECD Hourly Earnings v1.0 returned manufacturing and private-sector adjusted indexes (`USA.EAR.IX.Y.C.S1.M` and `USA.EAR.IX.Y._Z.S1D.M`), each with 57 normal observations from January 2022 through September 2026. Only the separately published KEI growth measure for nominal manufacturing wages was approved. Economy-wide and real wage-growth measures remain outside this release. |

[OECD Economic Outlook policy-rate annex](https://www.oecd.org/content/dam/oecd/en/publications/support-materials/2026/12/oecd-economic-outlook-volume-2026-issue-2_a0662bef/EO120_Annexes_E.pdf#page=48) · [OECD Global Debt Report](https://www.oecd.org/en/publications/global-debt-report-2026_e9d80efd-en/full-report/sovereign-borrowing-outlook_4470147b.html#figure-d1e8274) · [OECD two-year chart](https://www.oecd.org/en/publications/oecd-economic-surveys-united-states-2024_cdfff156-en/full-report.html) · [Census retail methodology](https://www.census.gov/econ/overview/re0400.html) · [University of Michigan usage terms](https://data.sca.isr.umich.edu/agreement.php) · [ISM PMI usage terms](https://www.ismworld.org/globalassets/pub/research-and-surveys/rob/pmi/r4in202610pmi.pdf#page=4) · [BEA PCE price index](https://www.bea.gov/data/personal-consumption-expenditures-price-index) · [OECD Hourly Earnings](https://data-explorer.oecd.org/vis?df%5Bag%5D=OECD.SDD.TPS&df%5Bid%5D=DSD_EAR%40DF_HOU_EAR)

The unresolved `NonProductionDataflow=true` annotation appears on KEI, FINMARK and the yearly public-finance flow. Each dataflow remains separately pinned. Scheduled synchronization remains opt-in. Country Workspace display changes are deferred. The existing UI needs support for annual dates and the new units before activating the extension against that UI.


### Isolated import and verification

The existing scheduler imported 264 observations across eight series in one disposable PostgreSQL 17/pgvector database, including all 134 observations for the unchanged core series. The additional manufacturing earnings series was then verified in a separate disposable instance with the other imports disabled, adding 57 observations. Across both checks, 187 observations belonged to the six new series. All latest rows carried normal observation flag A. Previously absent periods remained absent. The annual 2025 debt ratio was available, while fiscal balance and net interest ended in 2024.

| Added indicator | Rows | First → latest | Latest value |
|---|---:|---|---:|
| 10-year Treasury yield | 59 | Jan 2022 → Nov 2026 | 4.97% p.a. |
| Industrial production growth | 58 | Jan 2022 → Oct 2026 | 1.65938838577238% YoY |
| Manufacturing hourly earnings growth | 57 | Jan 2022 → Sep 2026 | 3.3880903490759% YoY |
| General government gross debt | 5 | 2021 → 2025 | 125.964% of GDP |
| General government fiscal balance | 4 | 2021 → 2024 | −8.04% of GDP |
| General government net interest spending | 4 | 2021 → 2024 | 4.2% of GDP |

Authenticated API reads preserved units, period bounds, provenance, provider flags and the local revision indicator. The repeated live windows produced no inserts, updates or revision rows, with unchanged observation checksums. The backend compiled, two focused Economy tests passed and all 24 Flyway migrations applied. The production database and running backend were outside these checks.
