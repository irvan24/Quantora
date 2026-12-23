# Research — Discounted Cash Flow & Valuation Uncertainty

valuation-033 · revision 2 · draft

## Objectives

- Forecast operating cash after tax and reinvestment.
- Match FCFF and FCFE to discount rates and interpret terminal value.
- Bridge from operating enterprise value to common share value.
- Compare sensitivity and multi-input scenarios.

## Scope

Beginner valuation. Nova amounts are modeled in nominal euros and refer to a fictional 1 January 2027 snapshot. Standalone examples and any filing facts have their own labeled inputs.

## Claim evidence

| Claim | Teaching assertion | Exact source ID and locator |
| --- | --- | --- |
| C1 | DCF expresses forecast monetary flows at a common date and sums them. | nyu-approach — Firm Valuation versus Equity Valuation and matching discount rates · os-dcf — Determining Cash Flow and The Discount Rate |
| C2 | Unlevered FCFF starts with operating profit after tax and reinvestment. CFO less capex may include interest and is not FCFF. FCFE includes net borrowing. | nyu-cash — Cash flows to Equity and Cash Flows to the Firm, operating taxes, reinvestment and changes in working capital · sec-nongaap — Questions 102.07, 103.01 and 103.02 |
| C3 | Match nominal euro FCFF with WACC and equity cash flows with cost of equity. Assumptions about weights, debt tax shield and risk matter. | nyu-approach — Firm Valuation versus Equity Valuation and matching discount rates · nyu-rates — Cost of capital, market-value funding weights and the debt tax adjustment · os-dcf — Determining Cash Flow and The Discount Rate |
| C4 | Terminal value is calculated at forecast end with the first post-forecast cash flow and g below WACC; perpetuity inputs apply only to a stable continuation. | nyu-terminal — Stable Growth Model, constraints and reinvestment assumptions |
| C5 | Add separately valued cash and subtract debt to reach equity before options. An exercise-value-only option allocation uses actual shares and excludes option time value. | nyu-bridge — Value of nonoperating assets, debt and outstanding employee options · nyu-options — The Effect of Employee Options, Treasury Stock Approach and time premium, PDF viewer pp. 22–23, printed pp. 444–445 |
| C6 | Sensitivity isolates selected variables; scenarios use coherent joint assumptions and do not inherently assign probabilities. | nyu-sensitivity — Sensitivity Analysis and A Variant on Sensitivity Analysis: Scenario Analysis |

## Reproducible calculations

Standalone PV pair €110/1.10 + €121/1.10² = €200. Nova valuation snapshot base case (€k) FY2027 FCFF 1,081.00, FY2028 1,320.48, FY2029 1,517.95, FY2030 1,658.84, FY2031 1,777.10. WACC 9.10% and stable g 2.50%. FY2032 FCFF 1,823.43; terminal at FY2031 close 27,627.69, discounted 17,873.96; five-year sum PV 5,589.70. EV 23,463.66, cash 4,831.50 and debt 1,600 produce 26,695.16 equity before options. Exercise-value-only option claim 1,144.09 leaves 25,551.08 common equity using unrounded inputs; quotient €20.44. The case dossier gives all sensitivity cells, growth/margin paths, and explicit formula assumptions.

[Case assumptions, full calculations and model boundaries](../../../../curriculum/nova-technologies-valuation.md). [Source records](sources.json) contain consultation dates, precise URLs and reuse decisions. Human approval is pending.
