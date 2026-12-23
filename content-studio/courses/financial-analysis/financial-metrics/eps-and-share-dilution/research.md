# Research — EPS & Share Dilution

financial-analysis-049 · revision 1 · draft

## Objectives

- Calculate basic EPS with time-weighted common shares.
- Calculate diluted EPS in a simple options case and explain the exclusions.
- Distinguish accounting dilution from an actual change in ownership.

## Scope

Beginner financial analysis. The Nova case uses selected US GAAP conventions and euro reporting. Interpret all hypothetical examples within their stated assumptions. Real figures, where used, come from historical SEC filings with the period and unit in the record.

## Claim evidence

| Claim | Teaching assertion | Exact source ID and locator |
| --- | --- | --- |
| C1 | Basic EPS divides income available to common by time-weighted actual shares. | fasb-eps — Paragraphs 8–9 and 11–18, Basic and Diluted EPS, antidilution and treasury stock method; background only · msft-10k — Part II Item 8, Note 2, numerator, weighted-average shares, stock awards, basic and diluted EPS · ias33 — About, numerator, denominator and potential common shares |
| C2 | Diluted EPS incorporates instruments that actually dilute under the modeled calculation. Options use assumed proceeds and period-average price. | fasb-eps — Paragraphs 8–9 and 11–18, Basic and Diluted EPS, antidilution and treasury stock method; background only · msft-10k — Part II Item 8, Note 2, numerator, weighted-average shares, stock awards, basic and diluted EPS |
| C3 | Anti-dilutive amounts are excluded. Instruments such as convertibles can change both numerator and denominator. IFRS IAS 33 and US ASC 260 share core principles but require framework-specific detail. | fasb-eps — Paragraphs 8–9 and 11–18, Basic and Diluted EPS, antidilution and treasury stock method; background only · fasb-update — BC14, PDF p. 36, Topic 260 denominator reconciliation and methods, corroboration only · ias33 — About, numerator, denominator and potential common shares |
| C4 | The Microsoft FY2025 exercise reconciles reported share counts using rounded filing figures. | msft-10k — Part II Item 8, Note 2, numerator, weighted-average shares, stock awards, basic and diluted EPS |

## Reproducible calculations

Nova FY2025: 1,000,000×181/365+1,250,000×184/365=1,126,027.397 shares; €904,500 / denominator = €0.8033 (basic), €0.7962 (diluted with 10,000 increment). FY2026: 100,000 − €900,000/€12 =25,000 increment, denominators 1.25m and 1.275m; €1,189,500 gives €0.9516 / €0.9329. FY2024 out-of-money options excluded. Microsoft FY2025 7,433m+32m=7,465m diluted; USD 101,832m divided by each denominator rounds to $13.70 / $13.64.

[Source records](sources.json) contain consultation dates, precise URLs and reuse decisions. Case inputs are in the [Nova financial dossier](../../../../curriculum/nova-technologies.md). Human approval is pending.
