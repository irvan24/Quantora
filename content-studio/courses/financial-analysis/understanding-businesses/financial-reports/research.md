# Research — Understanding Financial Reports

financial-analysis-016 · revision 3 · draft

## Objectives

- Locate statements, notes and management’s explanation in a U.S. filing.
- Interpret fiscal dates, annual and interim periods, currency and scale.
- Construct a trailing-period total for a flow without double counting.

## Scope

Beginner financial analysis. The Nova case uses selected US GAAP conventions and euro reporting. Interpret all hypothetical examples within their stated assumptions. Real figures, where used, come from historical SEC filings with the period and unit in the record.

## Claim evidence

| Claim | Teaching assertion | Exact source ID and locator |
| --- | --- | --- |
| C1 | U.S. reporting roles for Forms 10-K and 10-Q, MD&A and financial statement notes. | filing — Introduction and Part II Items 7 and 8 · sec-edgar — Financial Information and Results of Operations, 10-K and 10-Q rows |
| C2 | Annual and interim columns cover different periods. Fiscal year dates, currency, scale, and balance versus flow determine comparability. | sec-frm — Topic 1, Financial Statements Required, Form 10-Q comparison row · msft-10k — Cover and Part II Item 8, Income Statements and Balance Sheets · msft-10q — Cover and Part I Item 1, Income Statements and Cash Flows Statements, three/nine-month headings |
| C3 | Use four non-overlapping quarters or annual plus current YTD less prior comparable YTD for additive TTM amounts. Arithmetic derivation, verified against Microsoft filed period structure. | msft-10k — Cover and Part II Item 8, Income Statements and Balance Sheets · msft-10q — Cover and Part I Item 1, Income Statements and Cash Flows Statements, three/nine-month headings |
| C4 | Reporting frameworks can change the presentation and must be read from the filing. | ifrs18 — About, effective date and annual comparative amounts |

## Reproducible calculations

Standalone calendar-year TTM: prior FY €8m + current 9m €7m − prior 9m €6m = €9m. No FX or accounting policy change in example, no overlap. Microsoft FY2025 ended 30 June 2025; Q3 ended 31 March 2025, the three-month and nine-month columns differ.

[Source records](sources.json) contain consultation dates, precise URLs and reuse decisions. Case inputs are in the [Nova financial dossier](../../../../curriculum/nova-technologies.md). Human approval is pending.
