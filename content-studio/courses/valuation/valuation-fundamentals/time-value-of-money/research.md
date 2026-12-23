# Research — Time Value of Money

valuation-027 · revision 2 · draft

## Objectives

- Compound and discount dated amounts.
- Explain how timing, risk and rate conventions affect comparisons.

## Scope

Beginner valuation. Nova amounts are modeled in nominal euros and refer to a fictional 1 January 2027 snapshot. Standalone examples and any filing facts have their own labeled inputs.

## Claim evidence

| Claim | Teaching assertion | Exact source ID and locator |
| --- | --- | --- |
| C1 | Compounding moves present money forward; discounting expresses dated cash in equivalent present terms. | tvm — Single-Period Scenario and future/present value factors, annual compounding |
| C2 | For a fixed effective rate per period, multiply or divide by (1+r)^n and add PVs at the same valuation date. Original arithmetic examples. | tvm — Single-Period Scenario and future/present value factors, annual compounding |
| C3 | Align periods, currency, risk and nominal/real conventions. A modeled discount rate does not make an uncertain payment certain. | nyu-rates — Discount rate basics, required return and risk · nyu-consistency — 8. Currency Effects on Investment Analysis / 9. Real versus Nominal Investment Analysis |

## Reproducible calculations

€100 × 1.05 = €105. €105 ÷ 1.05² ≈ €95.24. At 10%, €110 after one year and €121 after two years each have PV €100, total €200. Rates are effective annual and cash payments assumed year-end.

[Case assumptions, full calculations and model boundaries](../../../../curriculum/nova-technologies-valuation.md). [Source records](sources.json) contain consultation dates, precise URLs and reuse decisions. Human approval is pending.
